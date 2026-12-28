package com.aotr.launcher.core;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts the blocks in LZMA2 data that is read through it. A block doesn't look back at what came before,
 * so several could be unpacked at the same time. We don't do that yet: this tells if it would help.
 */
final class BlockCounter extends FilterInputStream {
    private final AtomicInteger blocks;
    /** The start of a piece of data: a number that says what it is, and its size before and after packing. */
    private final byte[] header = new byte[5];
    private int length;
    private int left;

    BlockCounter(InputStream in, AtomicInteger blocks) {
        super(in);
        this.blocks = blocks;
    }

    private void count(byte[] data, int start, int end) {
        while (start < end) {
            if (left > 0) {
                int part = Math.min(left, end - start);
                left -= part;
                start += part;
                continue;
            }
            header[length++] = data[start++];
            int control = header[0] & 0xff;
            // The end. There is nothing after it
            if (control == 0) length = 0;
            if (length == 1 && (control == 1 || control >= 0xe0)) blocks.incrementAndGet();
            boolean packed = control >= 0x80;
            if (length < (packed ? 5 : 3)) continue;
            left = ((header[length - 2] & 0xff) << 8 | header[length - 1] & 0xff) + 1 + (control >= 0xc0 ? 1 : 0);
            length = 0;
        }
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        int read = super.read(buffer, offset, count);
        if (read > 0) count(buffer, offset, offset + read);
        return read;
    }
}
