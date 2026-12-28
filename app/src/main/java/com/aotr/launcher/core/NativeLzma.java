package com.aotr.launcher.core;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

/** Unpacks LZMA with the decoder from 7-Zip, which is much faster than the one in Java. See app/src/main/cpp/aotr. */
public final class NativeLzma extends InputStream {
    static {
        System.loadLibrary("aotr");
    }

    private final InputStream packed;
    private final byte[] input = new byte[1 << 16];
    private int next, length;
    private long unpacker;

    /** Fits {@link SetupUnpacker.Lzma}. */
    public NativeLzma(InputStream packed, byte[] properties) throws IOException {
        this.packed = packed;
        unpacker = create(properties);
        if (unpacker == 0) throw new IOException("Not enough memory to unpack");
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (offset < 0 || count < 0 || count > buffer.length - offset) throw new IndexOutOfBoundsException();
        if (unpacker == 0) throw new IOException("Closed");
        if (count == 0) return 0;
        while (true) {
            if (next == length) {
                next = 0;
                length = Math.max(0, packed.read(input));
            }
            long result = unpack(unpacker, input, next, length - next, buffer, offset, count);
            if (result == -1) throw new IOException("The packed data is damaged");
            int used = (int)(result >>> 32), made = (int)result;
            next += used;
            if (made > 0) return made;
            // There is nothing left to unpack, or something is missing
            if (used == 0) {
                if (length == 0) throw new EOFException();
                return -1;
            }
        }
    }

    @Override
    public void close() throws IOException {
        if (unpacker != 0) destroy(unpacker);
        unpacker = 0;
        packed.close();
    }

    private static native long create(byte[] properties);
    private static native long unpack(long unpacker, byte[] packed, int start, int length, byte[] buffer, int offset, int count);
    private static native void destroy(long unpacker);
}
