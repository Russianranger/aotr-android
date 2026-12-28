package com.aotr.launcher.core;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The packed files of an installer made with Inno Setup. They are in numbered parts next to its program,
 * and simply continue from one part to the next. Several threads can read from this at the same time.
 */
final class InnoSlices implements Closeable {
    private static final byte[] CHUNK_MARK = {'z', 'l', 'b', 0x1a};

    private static final class Slice {
        final String name;
        final FileChannel channel;
        /** Where the packed data starts, after the part's own header. */
        final long start;
        final long end;

        Slice(File file, long start) throws IOException {
            name = file.getName();
            channel = FileChannel.open(file.toPath(), StandardOpenOption.READ);
            this.start = start;
            end = channel.size();
        }
    }

    private final InnoSetup setup;
    private final String baseName;
    private final Map<String, File> parts = new HashMap<>();
    private final Map<Integer, Slice> slices = new HashMap<>();

    InnoSlices(InnoSetup setup) {
        this.setup = setup;
        String name = setup.program.getName();
        baseName = name.substring(0, name.lastIndexOf('.'));
        File[] files = setup.program.getAbsoluteFile().getParentFile().listFiles();
        if (files != null) for (File file : files) parts.put(file.getName().toLowerCase(Locale.ENGLISH), file);
    }

    private synchronized Slice open(int number) throws IOException {
        Slice slice = slices.get(number);
        if (slice != null) return slice;
        if (setup.dataStart != 0) slice = new Slice(setup.program, setup.dataStart);
        else {
            String name = baseName + "-" + (number / setup.slicesPerDisk + 1)
                        + (setup.slicesPerDisk == 1 ? "" : (char)('a' + number % setup.slicesPerDisk)) + ".bin";
            File file = parts.get(name.toLowerCase(Locale.ENGLISH));
            if (file == null) throw new EOFException(name + " is missing");
            slice = new Slice(file, startOf(file));
        }
        slices.put(number, slice);
        return slice;
    }

    /** Each part starts with a name for the format and its own size, in 4 or 8 bytes. */
    private static long startOf(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            byte[] id = new byte[8];
            if (in.read(id) != id.length) throw new EOFException(file.getName() + " is cut short");
            String text = new String(id, StandardCharsets.ISO_8859_1);
            if (text.equals("idska32\u001a")) return 12;
            if (text.equals("idskb32\u001a")) return 16;
            throw new InnoSetup.UnknownFormat("start of " + file.getName());
        }
    }

    /** The packed bytes of the chunk that this file is in. */
    InputStream read(InnoSetup.Location chunk) throws IOException {
        ChunkStream in = new ChunkStream(chunk);
        byte[] mark = new byte[CHUNK_MARK.length];
        in.left = mark.length;
        for (int i = 0; i < mark.length; i++) mark[i] = (byte)in.read();
        if (!Arrays.equals(mark, CHUNK_MARK)) throw new IOException("The installer is damaged");
        in.left = chunk.chunkSize;
        return new BufferedInputStream(in, 1 << 16);
    }

    private final class ChunkStream extends InputStream {
        private final int lastSlice;
        private int number;
        private Slice slice;
        private long position;
        private long left;

        ChunkStream(InnoSetup.Location chunk) throws IOException {
            lastSlice = chunk.lastSlice;
            number = chunk.firstSlice;
            slice = open(number);
            position = setup.dataStart + chunk.chunkStart;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            if (count == 0) return 0;
            if (left == 0) return -1;
            while (position >= slice.end) {
                if (number == lastSlice) throw new EOFException(slice.name + " is cut short");
                slice = open(++number);
                position = slice.start;
            }
            int wanted = (int)Math.min(count, Math.min(left, slice.end - position));
            int read = slice.channel.read(ByteBuffer.wrap(buffer, offset, wanted), position);
            if (read <= 0) throw new EOFException(slice.name + " is cut short");
            position += read;
            left -= read;
            return read;
        }
    }

    @Override
    public synchronized void close() throws IOException {
        for (Slice slice : slices.values()) slice.channel.close();
        slices.clear();
    }
}
