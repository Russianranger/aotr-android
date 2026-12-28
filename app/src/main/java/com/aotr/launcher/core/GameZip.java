package com.aotr.launcher.core;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/** Looks inside a ZIP without unpacking it, and unpacks the game or its installer from it. */
public final class GameZip {
    public enum Kind {
        /** A copy of an installed game, ready to unpack. */
        GAME,
        /** The mod team's Windows installer, which has to be unpacked and then run. */
        INSTALLER,
        OTHER
    }

    public interface Progress {
        /** Return false to stop. */
        boolean onProgress(long bytesDone, long bytesTotal);
    }

    private static final String MARKER = GameFolder.ENGINE + "/" + GameFolder.PROGRAM;

    public final Kind kind;
    /** Where the game or installer starts inside the ZIP: empty, or a path that ends with a slash. */
    final String prefix;
    /** Size of its files once unpacked. */
    public final long unpackedSize;

    private GameZip(Kind kind, String prefix, long unpackedSize) {
        this.kind = kind;
        this.prefix = prefix;
        this.unpackedSize = unpackedSize;
    }

    /**
     * Opens a ZIP. Some Windows tools store accented names in the old DOS encoding without saying
     * so, and Java refuses to read those as UTF-8.
     */
    public static ZipFile open(File file) throws IOException {
        ZipFile zip = null;
        try {
            zip = new ZipFile(file);
            Collections.list(zip.entries());
            return zip;
        }
        catch (ZipException | IllegalArgumentException e) {
            if (zip != null) zip.close();
            return new ZipFile(file, Charset.isSupported("IBM437") ? Charset.forName("IBM437") : StandardCharsets.ISO_8859_1);
        }
    }

    public static GameZip inspect(ZipFile zip) {
        String prefix = null;
        String installerPrefix = null;
        for (ZipEntry entry : Collections.list(zip.entries())) {
            String name = cleanName(entry);
            String lower = name.toLowerCase(Locale.ENGLISH);
            if (lower.equals(MARKER) || lower.endsWith("/" + MARKER)) {
                String found = name.substring(0, name.length() - MARKER.length());
                if (prefix == null || found.length() < prefix.length()) prefix = found;
            }
            String folder = name.substring(0, name.lastIndexOf('/') + 1);
            if (GameFolder.isInstallerName(name.substring(folder.length()))
                && (installerPrefix == null || folder.length() < installerPrefix.length())) installerPrefix = folder;
        }
        Kind kind = prefix != null ? Kind.GAME : installerPrefix != null ? Kind.INSTALLER : Kind.OTHER;
        if (kind == Kind.OTHER) return new GameZip(kind, "", 0);
        if (kind == Kind.INSTALLER) prefix = installerPrefix;

        long size = 0;
        for (ZipEntry entry : Collections.list(zip.entries())) {
            if (!entry.isDirectory() && cleanName(entry).startsWith(prefix)) size += Math.max(0, entry.getSize());
        }
        return new GameZip(kind, prefix, size);
    }

    /**
     * Unpacks the game or installer into a folder. Files that are already there with the right size
     * are kept, so an import that was interrupted carries on where it stopped.
     */
    public void extract(ZipFile zip, File target, Progress progress) throws IOException {
        if (kind == Kind.OTHER) throw new IOException("This ZIP doesn't hold the game or its installer");
        String safeRoot = target.getCanonicalPath() + File.separator;
        byte[] buffer = new byte[1 << 17];
        long done = 0;

        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = cleanName(entry);
            if (!name.startsWith(prefix) || name.length() == prefix.length()) continue;

            File file = new File(target, name.substring(prefix.length()));
            // A crafted ZIP can use names like ../../file to write outside the folder
            if (!(file.getCanonicalPath() + File.separator).startsWith(safeRoot)) {
                throw new IOException("Unsafe path in ZIP: " + name);
            }
            if (entry.isDirectory()) {
                makeFolder(file);
                continue;
            }

            long size = entry.getSize();
            if (size >= 0 && file.isFile() && file.length() == size) {
                done += size;
                report(progress, done);
                continue;
            }

            makeFolder(file.getParentFile());
            // Unpack under another name first, so a half-written file is never mistaken for a whole one
            File partial = new File(file.getPath() + ".part");
            try (InputStream in = zip.getInputStream(entry);
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(partial), buffer.length)) {
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                    done += count;
                    report(progress, done);
                }
            }
            catch (IOException e) {
                partial.delete();
                throw e;
            }
            if (file.exists() && !file.delete() || !partial.renameTo(file)) {
                partial.delete();
                throw new IOException("Couldn't write " + file);
            }
        }
    }

    private void report(Progress progress, long done) throws InterruptedIOException {
        if (progress != null && !progress.onProgress(done, unpackedSize)) throw new InterruptedIOException("Stopped");
    }

    private static void makeFolder(File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) {
            throw new IOException("Couldn't create " + folder);
        }
    }

    /** Some Windows tools write backslashes into ZIP names. */
    private static String cleanName(ZipEntry entry) {
        return entry.getName().replace('\\', '/');
    }
}
