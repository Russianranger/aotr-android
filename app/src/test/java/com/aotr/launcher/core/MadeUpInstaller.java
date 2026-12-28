package com.aotr.launcher.core;

import org.tukaani.xz.FinishableWrapperOutputStream;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.LZMAOutputStream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Makes small installers in the format of Inno Setup 6.6.1 or 6.2, with only what the tests need. Real
 * ones from many versions are tested by tools/try_installers.py.
 */
final class MadeUpInstaller {
    static final int ONLY_IF_THERE = 1 << 13, ONLY_IF_MISSING = 1 << 16, IGNORE_VERSION = 1 << 17, NOT_COPIED = 1 << 19;
    /** Each numbered part holds this many bytes. */
    static final int PART = 5000;

    private static final class Entry {
        String target, components = "", tasks = "", languages = "", check = "";
        byte[] contents;
        long options, version = -1;
    }

    private final boolean old;
    private final InnoSetup.Compression compression;
    private final boolean solid;
    private final List<Entry> files = new ArrayList<>();
    private final List<String[]> registry = new ArrayList<>();
    String id;
    /** Changes the lists after they were written, to imitate a format that isn't known here. */
    int extraBytes;

    MadeUpInstaller(boolean old, InnoSetup.Compression compression, boolean solid) {
        this.old = old;
        this.compression = compression;
        this.solid = solid;
        id = old ? "Inno Setup Setup Data (6.1.0) (u)" : "Inno Setup Setup Data (6.6.1)";
    }

    MadeUpInstaller add(String target, byte[] contents, long... options) {
        Entry entry = new Entry();
        entry.target = target;
        entry.contents = contents;
        for (long option : options) entry.options |= option;
        files.add(entry);
        return this;
    }

    MadeUpInstaller add(String target, String contents, long... options) {
        return add(target, contents.getBytes(StandardCharsets.UTF_8), options);
    }

    /** For the file that was added last. */
    MadeUpInstaller when(String components, String tasks, String languages, String check) {
        Entry entry = files.get(files.size() - 1);
        entry.components = components;
        entry.tasks = tasks;
        entry.languages = languages;
        entry.check = check;
        return this;
    }

    MadeUpInstaller withVersion(long version) {
        files.get(files.size() - 1).version = version;
        return this;
    }

    MadeUpInstaller addRegistry(int root, String key, String name, InnoSetup.RegistryEntry.Type type, String data) {
        registry.add(new String[]{Integer.toString(root), key, name, Integer.toString(type.ordinal()), data});
        return this;
    }

    /** Writes the program and its parts, and returns the program. */
    File write(File folder) throws Exception {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        ByteBuffer locations = ByteBuffer.allocate(files.size() * 100).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> parts = new ArrayList<>();
        int partHeader = old ? 12 : 16;
        for (int start = 0; start < files.size(); ) {
            int end = solid ? files.size() : start + 1;
            ByteArrayOutputStream chunk = new ByteArrayOutputStream();
            for (Entry entry : files.subList(start, end)) chunk.write(entry.contents);
            byte[] data = pack(chunk.toByteArray());
            int position = packed.size(), length = 4 + data.length;
            int room = PART - partHeader;
            // Like the real one, a chunk doesn't start in the last bytes of a part
            if (room - position % room < 5) {
                packed.write(new byte[room - position % room]);
                position = packed.size();
            }
            packed.write(new byte[]{'z', 'l', 'b', 0x1a});
            packed.write(data);
            int offset = 0;
            for (Entry entry : files.subList(start, end)) {
                locations.putInt(position / room).putInt((position + length - 1) / room);
                if (old) locations.putInt(partHeader + position % room);
                else locations.putLong(partHeader + position % room);
                locations.putLong(offset).putLong(entry.contents.length).putLong(data.length);
                locations.put(MessageDigest.getInstance(old ? "SHA-1" : "SHA-256").digest(entry.contents));
                locations.putLong(133_800_000_000_000_000L).putInt((int)(entry.version >> 32)).putInt((int)entry.version);
                int hasVersion = entry.version == -1 ? 0 : 1;
                int isCompressed = compression == InnoSetup.Compression.STORED ? 0 : 1;
                if (old) locations.putShort((short)(hasVersion | 1 << 2 | isCompressed << 7));
                else locations.put((byte)(hasVersion | 1 << 1 | isCompressed << 4));
                offset += entry.contents.length;
            }
            start = end;
        }
        for (int start = 0; start < packed.size(); start += PART - partHeader) {
            int length = Math.min(PART - partHeader, packed.size() - start);
            ByteBuffer part = ByteBuffer.allocate(partHeader + length).order(ByteOrder.LITTLE_ENDIAN);
            part.put((old ? "idska32\u001a" : "idskb32\u001a").getBytes(StandardCharsets.US_ASCII));
            if (old) part.putInt(part.capacity());
            else part.putLong(part.capacity());
            part.put(packed.toByteArray(), start, length);
            parts.add(part.array());
        }
        for (int i = 0; i < parts.size(); i++) {
            Files.write(new File(folder, "AotR_Installer-" + (i / 2 + 1) + (char)('a' + i % 2) + ".bin").toPath(), parts.get(i));
        }

        ByteArrayOutputStream lists = new ByteArrayOutputStream();
        lists.write("MZ and a program".getBytes(StandardCharsets.US_ASCII));
        int table = lists.size();
        lists.write(new byte[old ? 44 : 64]);
        int start = lists.size();
        lists.write(java.util.Arrays.copyOf(id.getBytes(StandardCharsets.US_ASCII), 64));
        if (!old) lists.write(new byte[53]);
        writeBlock(lists, describe(), true);
        writeBlock(lists, java.util.Arrays.copyOf(locations.array(), locations.position() + extraBytes), false);

        byte[] program = lists.toByteArray();
        ByteBuffer values = ByteBuffer.wrap(program).order(ByteOrder.LITTLE_ENDIAN);
        values.position(table);
        values.put(new byte[]{'r', 'D', 'l', 'P', 't', 'S', (byte)0xcd, (byte)0xe6, (byte)0xd7, 0x7b, 0x0b, 0x2a}).putInt(old ? 1 : 2);
        if (old) values.putInt(table + 32, start).putInt(table + 40, checksum(program, table, 40));
        else values.putLong(table + 40, start).putInt(table + 60, checksum(program, table, 60));
        File file = new File(folder, "AotR_Installer.exe");
        Files.write(file.toPath(), program);
        return file;
    }

    private byte[] pack(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        LZMA2Options options = new LZMA2Options(1);
        options.setDictSize(1 << 16);
        switch (compression) {
            case STORED:
                return data;
            case ZLIB:
                try (OutputStream packer = new java.util.zip.DeflaterOutputStream(out)) {
                    packer.write(data);
                }
                break;
            case LZMA:
                out.write(new byte[]{0x5d, 0, 0, 1, 0});
                try (OutputStream packer = new LZMAOutputStream(out, options, true)) {
                    packer.write(data);
                }
                break;
            case LZMA2:
                out.write(8);
                try (OutputStream packer = options.getOutputStream(new FinishableWrapperOutputStream(out))) {
                    packer.write(data);
                }
                break;
            default:
                throw new IllegalArgumentException();
        }
        return out.toByteArray();
    }

    /** The first list: what the installer is called, what it has to offer, and where everything goes. */
    private byte[] describe() throws IOException {
        Lists out = new Lists();
        out.texts("Made up", "Made up 1.0", "", "", "", "", "", "", "", "1.0", "{sd}\\MadeUp").texts(new String[old ? 19 : 23]);
        out.integers(0, 0, 0, 0);
        // Languages, messages, permissions, types, components, tasks, folders
        out.integers(2, 1, 1, 2, 3, 2, 1);
        if (!old) out.integers(0);
        out.integers(files.size(), files.size(), 0, 0, registry.size(), 0, 0, 1, 0);
        int left = old ? 167 - 64 : 150 - 68;
        byte[] rest = new byte[left];
        int method = left - 6 - 11 - (old ? 2 : 0);
        rest[method] = (byte)compression.ordinal();
        rest[method - 10] = 2;
        out.write(rest);

        for (String language : new String[]{"german", "english"}) {
            out.texts(language).texts(new String[old ? 5 : 3]).integers(3).write(new byte[3]);
            out.integers(0, 0, 0).write(new byte[old ? 21 : 19]);
        }
        out.texts("Message", "Text").integers(-1);
        out.integers(2).write(new byte[2]);
        for (String type : new String[]{"full", "small"}) out.texts(type, "", "", "").write(new byte[30]);
        for (String[] component : new String[][]{{"main", "small", "1"}, {"Music", "full", "0"}, {"extras", "small", "0"}}) {
            out.texts(component[0], "", component[1], "", "").write(new byte[33]);
            out.write(component[2].equals("1") ? 1 : 0);
            out.write(new byte[8]);
        }
        for (String task : new String[]{"icon", "rare"}) {
            out.texts(task, "", "", "", "", "").write(new byte[25]);
            out.write(task.equals("rare") ? 2 : 0);
        }
        out.texts("{app}\\aotr\\Maps", "", "", "", "", "", "").write(new byte[27]);
        for (int i = 0; i < files.size(); i++) {
            Entry entry = files.get(i);
            out.texts("", entry.target, "", "", entry.components, entry.tasks, entry.languages, entry.check, "", "");
            if (!old) {
                out.texts(new String[5]).integers(1).write(0);
                out.write(new byte[33]);
            }
            out.write(new byte[20]);
            out.integers(i).write(new byte[14]);
            for (int j = 0; j < (old ? 4 : 5); j++) out.write((int)(entry.options >> 8 * j));
            out.write(0);
        }
        for (String[] entry : registry) {
            out.texts(entry[1], entry[2], entry[4], "", "", "", "", "", "").write(new byte[20]);
            out.integers(Integer.parseInt(entry[0])).write(new byte[2]);
            out.write(Integer.parseInt(entry[3]));
            out.write(new byte[2]);
        }
        out.texts("{app}\\redist\\setup.exe", "/quiet", "", "", "", "", "", "", "", "", "", "", "").write(new byte[27]);
        return out.toByteArray();
    }

    /** Pieces of up to 4 KB with a checksum each. */
    private void writeBlock(OutputStream out, byte[] data, boolean isPacked) throws IOException {
        if (isPacked) {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            packed.write(new byte[]{0x5d, 0, 0, 1, 0});
            LZMA2Options options = new LZMA2Options(1);
            options.setDictSize(1 << 16);
            try (OutputStream packer = new LZMAOutputStream(packed, options, true)) {
                packer.write(data);
            }
            data = packed.toByteArray();
        }
        ByteArrayOutputStream pieces = new ByteArrayOutputStream();
        for (int start = 0; start < data.length; start += 4096) {
            int length = Math.min(4096, data.length - start);
            pieces.write(integer(checksum(data, start, length)));
            pieces.write(data, start, length);
        }
        byte[] header = java.util.Arrays.copyOf(integer(pieces.size()), 5);
        header[4] = (byte)(isPacked ? 1 : 0);
        out.write(integer(checksum(header, 0, header.length)));
        out.write(header);
        pieces.writeTo(out);
    }

    private static int checksum(byte[] data, int start, int length) {
        CRC32 crc = new CRC32();
        crc.update(data, start, length);
        return (int)crc.getValue();
    }

    private static byte[] integer(int value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array();
    }

    private static final class Lists extends ByteArrayOutputStream {
        Lists texts(String... texts) throws IOException {
            for (String text : texts) {
                byte[] bytes = (text == null ? "" : text).getBytes(StandardCharsets.UTF_16LE);
                write(integer(bytes.length));
                write(bytes);
            }
            return this;
        }

        Lists integers(int... values) throws IOException {
            for (int value : values) write(integer(value));
            return this;
        }
    }
}
