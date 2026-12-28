package com.aotr.launcher.core;

import org.tukaani.xz.LZMAInputStream;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * Lists what is in a Windows installer made with Inno Setup, without running it. The format isn't
 * documented, and changes with most versions. This follows the definitions in Inno Setup's own source
 * (Shared.Struct.pas), from version 6.0 to 7.1. A newer version is read like the newest one known here,
 * and turned down if that doesn't add up.
 */
public final class InnoSetup {
    /** Thrown if this isn't such an installer, or one that can't be read here. */
    public static final class UnknownFormat extends IOException {
        UnknownFormat(String message) {
            super(message);
        }
    }

    /** How the files are packed, in the order of the numbers in the installer. */
    public enum Compression { STORED, ZLIB, BZIP2, LZMA, LZMA2, ZSTD }

    /** What decides if an entry gets used. Each is empty if it doesn't matter. */
    public static final class Conditions {
        public final String components, tasks, languages, check;

        private Conditions(Source in) throws IOException {
            components = in.text();
            tasks = in.text();
            languages = in.text();
            check = in.text();
            // AfterInstall and BeforeInstall: steps of the installer's own program
            in.skipTexts(2);
        }
    }

    /** A file the installer puts somewhere. */
    public static final class FileEntry {
        /** For example {app}\aotr\data\ini\object.ini */
        public final String target;
        public final Conditions conditions;
        /** The place of its contents in {@link #locations}, or -1 if they aren't in the installer. */
        public final int location;
        public final boolean isUninstaller;
        /** True for a file that the installer only uses itself, or deletes again at the end. */
        public final boolean isTemporary;
        public final boolean onlyIfMissing, onlyIfThere, ignoresVersion, mayNotExist;

        private FileEntry(Source in, int version) throws IOException {
            in.skipTexts(1);
            target = in.text();
            in.skipTexts(2);
            conditions = new Conditions(in);
            if (version >= 60500) {
                in.skipTexts(5);
                in.skipBytes(in.integer());
                in.skip(33);
            }
            in.skip(20);
            location = in.integer();
            in.skip(14);
            if (version >= 70000) in.skip(1);
            long options = in.bits(version >= 60700 ? 8 : version >= 60500 ? 5 : 4);
            isUninstaller = in.number(1) == 1;
            isTemporary = has(options, 3) || has(options, 19);
            mayNotExist = has(options, 9);
            onlyIfThere = has(options, 13);
            onlyIfMissing = has(options, 16);
            ignoresVersion = has(options, 17);
        }
    }

    /** Where the contents of a file are. Several files can share a chunk, which is unpacked as a whole. */
    public static final class Location {
        public final int firstSlice, lastSlice;
        public final long chunkStart, chunkSize, offset, size;
        public final byte[] hash;
        /** Windows counts in steps of 100 nanoseconds from the year 1601. */
        public final long time;
        public final boolean timeIsUtc, callsAreAbsolute, isEncrypted, isCompressed;
        /** Four numbers of 16 bits each, or -1 if the file has no version. */
        public final long fileVersion;

        private Location(Source in, int version) throws IOException {
            firstSlice = in.integer();
            lastSlice = in.integer();
            chunkStart = version >= 60502 ? in.number(8) : in.number(4);
            offset = in.number(8);
            size = in.number(8);
            chunkSize = in.number(8);
            hash = in.bytes(version >= 60400 ? 32 : 20);
            time = in.number(8);
            long numbers = in.number(4) << 32 | in.number(4);
            long flags = in.number(version >= 60403 ? 1 : 2);
            if (version >= 60300 && version < 60403) in.skip(1);
            // The first versions had more flags, in between
            boolean few = version >= 60403;
            fileVersion = has(flags, 0) ? numbers : -1;
            timeIsUtc = has(flags, few ? 1 : 2);
            callsAreAbsolute = has(flags, few ? 2 : 4);
            isEncrypted = has(flags, few ? 3 : 6);
            isCompressed = has(flags, few ? 4 : 7);
        }

        /** The time in milliseconds since 1970, in this device's time zone if the installer doesn't say which. */
        public long timeInMillis() {
            long millis = time / 10000 - 11644473600000L;
            return timeIsUtc ? millis : millis - TimeZone.getDefault().getOffset(millis);
        }

        /** True if the other file's contents are in the same chunk. */
        boolean sharesChunk(Location other) {
            return firstSlice == other.firstSlice && chunkStart == other.chunkStart;
        }
    }

    /** A value the installer writes to the Windows registry. */
    public static final class RegistryEntry {
        /** The numbers Windows uses for its root keys. */
        public static final int LOCAL_MACHINE = 0x80000002;

        public final int root;
        public final String key, name;
        /** Text for text, $ and hex digits for a number, or one character for each byte. */
        public final String data;
        public final Conditions conditions;
        public final Type type;

        public enum Type { NONE, TEXT, EXPANDED_TEXT, NUMBER, BINARY, TEXTS, LONG_NUMBER }

        private RegistryEntry(Source in, int version) throws IOException {
            key = in.text();
            name = in.text();
            data = in.text();
            conditions = new Conditions(in);
            in.skip(20);
            root = in.integer();
            in.skip(2);
            type = pick(Type.values(), in.number(1));
            in.skip(version >= 70000 ? 3 : 2);
        }
    }

    /** A program the installer runs at the end. */
    public static final class RunEntry {
        public final String program, arguments;
        public final Conditions conditions;

        private RunEntry(Source in, int version) throws IOException {
            program = in.text();
            arguments = in.text();
            in.skipTexts(5);
            conditions = new Conditions(in);
            in.skipTexts(version >= 70000 ? 1 : 0);
            in.skip(version >= 70000 ? 28 : 27);
        }
    }

    /** A part of the program that can be left out, or a task such as making a shortcut. */
    public static final class Choice {
        public final String name;
        /** The types of installation that include a component. Empty for a task. */
        public final String types;
        /** True for a component that is always there, or a task that is off unless it is chosen. */
        public final boolean isFixed, isUnchecked;

        private Choice(String name, String types, boolean isFixed, boolean isUnchecked) {
            this.name = name;
            this.types = types;
            this.isFixed = isFixed;
            this.isUnchecked = isUnchecked;
        }
    }

    private static final byte[] TABLE_ID = {'r', 'D', 'l', 'P', 't', 'S', (byte)0xcd, (byte)0xe6, (byte)0xd7, 0x7b, 0x0b, 0x2a};
    /** The part of the program that knows where everything is comes long before this. */
    private static final int SEARCH_LIMIT = 32 << 20;
    private static final Pattern ID = Pattern.compile("Inno Setup Setup Data \\((\\d+)\\.(\\d+)\\.(\\d+)[^)]*\\)");
    /** Far more than any real installer has. Keeps a misread number from filling the memory. */
    private static final int MOST_ENTRIES = 2_000_000;

    public final File program;
    /** For example 6.6.1. This is the version of the format: some versions of Inno Setup share one. */
    public final String version;
    public final String appName, appVersion;
    public final Compression compression;
    public final int slicesPerDisk;
    /** Where the packed files start inside the program itself, or 0 if they are in files next to it. */
    public final long dataStart;
    public final List<String> languages = new ArrayList<>(), types = new ArrayList<>();
    public final List<Choice> components = new ArrayList<>(), tasks = new ArrayList<>();
    public final List<String> folders = new ArrayList<>();
    public final List<FileEntry> files = new ArrayList<>();
    public final List<Location> locations = new ArrayList<>();
    public final List<RegistryEntry> registry = new ArrayList<>();
    public final List<RunEntry> programs = new ArrayList<>();

    /** Reads the installer's lists. That takes a moment, but doesn't unpack any files. */
    public InnoSetup(File program) throws IOException {
        this.program = program;
        try (RandomAccessFile file = new RandomAccessFile(program, "r")) {
            long[] starts = findStarts(file);
            dataStart = starts[1];

            file.seek(starts[0]);
            byte[] id = new byte[64];
            file.readFully(id);
            Matcher match = ID.matcher(new String(id, StandardCharsets.ISO_8859_1));
            if (!match.lookingAt()) throw new UnknownFormat("no Inno Setup data");
            version = match.group(1) + "." + match.group(2) + "." + match.group(3);
            int number = Integer.parseInt(match.group(1)) * 10000 + Integer.parseInt(match.group(2)) * 100 + Integer.parseInt(match.group(3));
            if (number < 60000) throw new UnknownFormat("Inno Setup " + version);

            if (number >= 60500) {
                byte[] encryption = new byte[53];
                file.readFully(encryption);
                // Everything is encrypted, so that nothing can be read without the password
                if (encryption[4] == 2) throw new UnknownFormat("encrypted");
            }

            Source in = new Source(new Block(file));
            String[] texts = new String[number >= 70101 ? 38 : number >= 60700 ? 39 : number >= 60500 ? 34 : number >= 60402 ? 33 : number >= 60300 ? 32 : 30];
            for (int i = 0; i < texts.length; i++) texts[i] = in.text();
            appName = texts[0];
            appVersion = texts[9];
            for (int i = 0; i < 4; i++) in.skipBytes(in.integer());

            int[] counts = new int[number >= 60500 ? 17 : 16];
            for (int i = 0; i < counts.length; i++) counts[i] = checkCount(in.integer());
            int next = 0;
            int languageCount = counts[next++], messages = counts[next++], permissions = counts[next++], typeCount = counts[next++],
                componentCount = counts[next++], taskCount = counts[next++], folderCount = counts[next++],
                keys = number >= 60500 ? counts[next++] : 0, fileCount = counts[next++], locationCount = counts[next++],
                icons = counts[next++], inis = counts[next++], registryCount = counts[next++],
                installDeletes = counts[next++], uninstallDeletes = counts[next++], runs = counts[next];

            // What is left of the header has a fixed size. The two values we need are the same distance from its end
            // in every version, apart from the options at the end and two sets of processors before version 6.3
            int options = number >= 60700 ? 8 : number >= 60300 && number < 60400 ? 7 : 6;
            byte[] rest = in.bytes(headerSize(number) - counts.length * 4);
            int method = rest.length - options - 11 - (number < 60300 ? 2 : 0);
            compression = pick(Compression.values(), rest[method]);
            slicesPerDisk = ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN).getInt(method - 10);
            if (slicesPerDisk < 1 || slicesPerDisk > 26) throw new UnknownFormat("slices");

            for (int i = 0; i < languageCount; i++) {
                languages.add(in.text());
                in.skipTexts(number >= 60600 ? 3 : 5);
                for (int j = 0; j < 4; j++) in.skipBytes(in.integer());
                in.skip(number >= 60600 ? 19 : 21);
            }
            for (int i = 0; i < messages; i++) {
                in.skipTexts(2);
                in.skip(4);
            }
            for (int i = 0; i < permissions; i++) in.skipBytes(in.integer());
            for (int i = 0; i < typeCount; i++) {
                types.add(in.text());
                in.skipTexts(3);
                in.skip(30);
            }
            for (int i = 0; i < componentCount; i++) {
                String name = in.text();
                in.skipTexts(1);
                String inTypes = in.text();
                in.skipTexts(2);
                in.skip(number >= 60700 ? 30 : 33);
                boolean fixed = has(in.number(1), 0);
                in.skip(8);
                components.add(new Choice(name, inTypes, fixed, false));
            }
            for (int i = 0; i < taskCount; i++) {
                String name = in.text();
                in.skipTexts(5);
                in.skip(number >= 60700 ? 22 : 25);
                tasks.add(new Choice(name, "", false, has(in.number(1), 1)));
            }
            for (int i = 0; i < folderCount; i++) {
                folders.add(in.text());
                in.skipTexts(6);
                in.skip(27);
            }
            for (int i = 0; i < keys; i++) in.skipTexts(3);
            for (int i = 0; i < fileCount; i++) files.add(new FileEntry(in, number));
            for (int i = 0; i < icons; i++) {
                in.skipTexts(13);
                in.skip(number >= 60100 ? 48 : 32);
            }
            for (int i = 0; i < inis; i++) {
                in.skipTexts(10);
                in.skip(21);
            }
            for (int i = 0; i < registryCount; i++) registry.add(new RegistryEntry(in, number));
            for (int i = 0; i < installDeletes + uninstallDeletes; i++) {
                in.skipTexts(7);
                in.skip(21);
            }
            for (int i = 0; i < runs; i++) programs.add(new RunEntry(in, number));
            // The pictures for the installer's window come next. A second block has the locations
            in.close();

            Source second = new Source(new Block(file));
            for (int i = 0; i < locationCount; i++) locations.add(new Location(second, number));
            if (!second.isAtEnd()) throw new UnknownFormat("more data than expected");
            second.close();
        }
        check();
    }

    private static int headerSize(int version) {
        return version >= 70000 ? 166 : version >= 60700 ? 162 : version >= 60601 ? 150 : version >= 60600 ? 149
             : version >= 60502 ? 141 : version >= 60500 ? 133 : version >= 60400 ? 177 : version >= 60300 ? 166 : 167;
    }

    /** Makes sure that the lists fit together, which they only do if every entry was read correctly. */
    private void check() throws UnknownFormat {
        for (Location location : locations) {
            if (location.firstSlice < 0 || location.lastSlice < location.firstSlice || location.chunkStart < 0
                || location.chunkSize < 0 || location.offset < 0 || location.size < 0) throw new UnknownFormat("locations");
        }
        boolean[] used = new boolean[locations.size()];
        for (FileEntry file : files) {
            if (file.location < -1 || file.location >= used.length) throw new UnknownFormat("files");
            if (file.location != -1) used[file.location] = true;
        }
        for (boolean one : used) if (!one) throw new UnknownFormat("unused locations");
    }

    /** Finds the table that says where the installer's lists and its packed files start. */
    private static long[] findStarts(RandomAccessFile file) throws IOException {
        byte[] data = new byte[(int)Math.min(file.length(), SEARCH_LIMIT)];
        file.seek(0);
        file.readFully(data);
        for (int start = indexOf(data, TABLE_ID, 0); start != -1; start = indexOf(data, TABLE_ID, start + 1)) {
            ByteBuffer table = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            table.position(start + TABLE_ID.length);
            if (table.remaining() < 52) break;
            int version = table.getInt();
            int size = version == 1 ? 44 : 64;
            CRC32 crc = new CRC32();
            crc.update(data, start, size - 4);
            if ((int)crc.getValue() != table.getInt(start + size - 4)) continue;
            if (version == 1) return new long[]{table.getInt(start + 32) & 0xffffffffL, table.getInt(start + 36) & 0xffffffffL};
            return new long[]{table.getLong(start + 40), table.getLong(start + 48)};
        }
        throw new UnknownFormat("not an Inno Setup installer");
    }

    private static int indexOf(byte[] data, byte[] part, int from) {
        for (int i = from; i <= data.length - part.length; i++) {
            int j = 0;
            while (j < part.length && data[i + j] == part[j]) j++;
            if (j == part.length) return i;
        }
        return -1;
    }

    private static int checkCount(int count) throws UnknownFormat {
        if (count < 0 || count > MOST_ENTRIES) throw new UnknownFormat("counts");
        return count;
    }

    private static boolean has(long bits, int number) {
        return (bits >> number & 1) != 0;
    }

    private static <T> T pick(T[] values, long number) throws UnknownFormat {
        if (number < 0 || number >= values.length) throw new UnknownFormat("values");
        return values[(int)number];
    }

    /** A part of the installer's lists: pieces of up to 4 KB with a checksum each, usually packed with LZMA. */
    private static final class Block extends InputStream {
        private final RandomAccessFile file;
        private final long end;
        final boolean isCompressed;
        private final byte[] piece = new byte[4096];
        private int next, length;

        Block(RandomAccessFile file) throws IOException {
            this.file = file;
            long start = file.getFilePointer();
            byte[] header = new byte[13];
            file.readFully(header, 0, (int)Math.min(header.length, file.length() - start));
            ByteBuffer values = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            // The size has 4 bytes in older versions and 8 in newer ones. The checksum shows which it is
            for (int bytes = 4; ; bytes += 4) {
                if (bytes > 8) throw new UnknownFormat("checksum of a header");
                CRC32 crc = new CRC32();
                crc.update(header, 4, bytes + 1);
                if ((int)crc.getValue() != values.getInt(0)) continue;
                long size = bytes == 4 ? values.getInt(4) & 0xffffffffL : values.getLong(4);
                isCompressed = header[4 + bytes] != 0;
                file.seek(start + 5 + bytes);
                end = file.getFilePointer() + size;
                if (size < 0 || end > file.length()) throw new EOFException("The installer is cut short");
                break;
            }
        }

        private boolean fill() throws IOException {
            if (next < length) return true;
            long left = end - file.getFilePointer();
            if (left < 5) return false;
            byte[] sum = new byte[4];
            file.readFully(sum);
            length = (int)Math.min(left - 4, piece.length);
            next = 0;
            file.readFully(piece, 0, length);
            CRC32 crc = new CRC32();
            crc.update(piece, 0, length);
            if ((int)crc.getValue() != ByteBuffer.wrap(sum).order(ByteOrder.LITTLE_ENDIAN).getInt()) throw new IOException("The installer is damaged");
            return true;
        }

        @Override
        public int read() throws IOException {
            return fill() ? piece[next++] & 0xff : -1;
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            if (count == 0) return 0;
            if (!fill()) return -1;
            int part = Math.min(count, length - next);
            System.arraycopy(piece, next, buffer, offset, part);
            next += part;
            return part;
        }

        /** Goes on to the block after this one. */
        @Override
        public void close() throws IOException {
            file.seek(end);
        }
    }

    /** Reads numbers and texts the way Delphi, the language of Inno Setup, stores them. */
    private static final class Source {
        private static final int LONGEST_TEXT = 1 << 28;
        private final Block block;
        private final InputStream in;
        private byte[] buffer = new byte[256];

        Source(Block block) throws IOException {
            this.block = block;
            InputStream content = block;
            if (block.isCompressed) {
                byte[] header = new byte[5];
                for (int i = 0; i < header.length; i++) header[i] = (byte)block.read();
                content = new LZMAInputStream(block, -1, header[0], ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(1));
            }
            in = new BufferedInputStream(content, 1 << 16);
        }

        private void fill(int count) throws IOException {
            if (count < 0 || count > LONGEST_TEXT) throw new UnknownFormat("length of a text");
            if (buffer.length < count) buffer = new byte[count];
            int done = 0;
            while (done < count) {
                int read = in.read(buffer, done, count - done);
                if (read == -1) throw new UnknownFormat("less data than expected");
                done += read;
            }
        }

        byte[] bytes(int count) throws IOException {
            fill(count);
            byte[] result = new byte[count];
            System.arraycopy(buffer, 0, result, 0, count);
            return result;
        }

        long number(int bytes) throws IOException {
            fill(bytes);
            long value = 0;
            for (int i = bytes - 1; i >= 0; i--) value = value << 8 | buffer[i] & 0xff;
            return value;
        }

        /** A set of options, one bit for each. */
        long bits(int bytes) throws IOException {
            return number(bytes);
        }

        int integer() throws IOException {
            return (int)number(4);
        }

        String text() throws IOException {
            int bytes = integer();
            if (bytes == 0) return "";
            fill(bytes);
            return new String(buffer, 0, bytes, StandardCharsets.UTF_16LE);
        }

        void skip(int bytes) throws IOException {
            fill(bytes);
        }

        void skipBytes(int bytes) throws IOException {
            fill(bytes);
        }

        void skipTexts(int count) throws IOException {
            for (int i = 0; i < count; i++) skipBytes(integer());
        }

        boolean isAtEnd() throws IOException {
            try {
                return in.read() == -1;
            }
            catch (EOFException e) {
                return true;
            }
        }

        void close() throws IOException {
            block.close();
        }
    }
}
