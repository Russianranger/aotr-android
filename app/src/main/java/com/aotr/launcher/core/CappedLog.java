package com.aotr.launcher.core;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * A log that can't grow without limit. It keeps its beginning, where programs say how they start, and its end,
 * where they say what went wrong. Each line is in the file right away, because the app can end at any moment.
 */
public final class CappedLog implements Closeable {
    private static final int LONGEST_LINE = 2000;
    private static final String BEFORE = ".before", END = ".end";

    private final File file;
    private final int limit;
    private OutputStream out;
    private long size;
    private String last;
    private int repeats, reported;

    /** Starts a new log. It takes up to three times the limit, in bytes. */
    public CappedLog(File file, int limit) throws IOException {
        this.file = file;
        this.limit = limit;
        delete(file);
        out = new FileOutputStream(file);
    }

    /** Adds a line, with something in front of it such as the time. A line that keeps coming back is only counted. */
    public synchronized void add(String prefix, String line) throws IOException {
        if (out == null) return;
        if (line.length() > LONGEST_LINE) line = line.substring(0, LONGEST_LINE) + "…";
        if (line.equals(last)) {
            if (++repeats == Math.max(10, reported * 10)) {
                write(prefix + "(the same " + repeats + " more times)");
                reported = repeats;
            }
            return;
        }
        if (repeats > reported) write(prefix + "(the same " + repeats + " more times in all)");
        last = line;
        repeats = reported = 0;
        write(prefix + line);
    }

    private void write(String text) throws IOException {
        byte[] bytes = (text + "\n").getBytes(StandardCharsets.UTF_8);
        if (size > 0 && size + bytes.length > limit) startNextPart();
        out.write(bytes);
        size += bytes.length;
    }

    /** The first part stays. After it, only the last two are kept. */
    private void startNextPart() throws IOException {
        out.close();
        File end = part(file, END), before = part(file, BEFORE);
        if (end.exists()) {
            before.delete();
            end.renameTo(before);
        }
        out = new FileOutputStream(end);
        size = 0;
    }

    @Override
    public synchronized void close() throws IOException {
        if (out != null) out.close();
        out = null;
    }

    /** The whole log, or null if there is none. */
    public static String read(File file) {
        String first = readPart(file), before = readPart(part(file, BEFORE)), end = readPart(part(file, END));
        if (first == null) return null;
        if (before != null) first += "(This log is long. Lines may be missing here.)\n" + before;
        return end == null ? first : first + end;
    }

    public static void delete(File file) {
        file.delete();
        part(file, BEFORE).delete();
        part(file, END).delete();
    }

    private static File part(File file, String name) {
        return new File(file.getPath() + name);
    }

    private static String readPart(File file) {
        try {
            return file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : null;
        }
        catch (IOException e) {
            return "(" + file.getName() + " can't be read: " + e.getMessage() + ")\n";
        }
    }
}
