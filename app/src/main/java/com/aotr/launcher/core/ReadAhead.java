package com.aotr.launcher.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/** Reads from another stream in a thread of its own, so that slow storage and a busy reader don't wait for each other. */
final class ReadAhead extends InputStream {
    private static final int PIECE = 1 << 20;
    private static final int PIECES = 8;

    private static final class Piece {
        final byte[] data = new byte[PIECE];
        int length;
        IOException problem;
    }

    private final BlockingQueue<Piece> empty = new ArrayBlockingQueue<>(PIECES), full = new ArrayBlockingQueue<>(PIECES);
    private final AtomicLong waited;
    private volatile boolean isClosed;
    private Piece current;
    private int next;

    /** Adds up in the second parameter how long the reader had to wait. */
    ReadAhead(InputStream in, AtomicLong waited) {
        this.waited = waited;
        for (int i = 0; i < PIECES; i++) empty.add(new Piece());
        new Thread(() -> {
            try (InputStream source = in) {
                Piece piece = empty.take();
                while (!isClosed) {
                    fill(piece, source);
                    full.put(piece);
                    if (piece.length == 0 || piece.problem != null) return;
                    piece = empty.take();
                }
            }
            catch (InterruptedException | IOException e) {
                // Nobody reads on
            }
        }, "ReadAhead").start();
    }

    private static void fill(Piece piece, InputStream in) {
        piece.length = 0;
        try {
            int read;
            while (piece.length < PIECE && (read = in.read(piece.data, piece.length, PIECE - piece.length)) != -1) piece.length += read;
        }
        catch (IOException e) {
            piece.problem = e;
        }
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (count == 0) return 0;
        while (current == null || next == current.length) {
            if (current != null) {
                // The last piece stays, so that reading on ends the same way again
                if (current.problem != null) throw current.problem;
                if (current.length == 0) return -1;
                empty.add(current);
            }
            try {
                current = SetupUnpacker.take(full, waited);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
            next = 0;
        }
        int part = Math.min(count, current.length - next);
        System.arraycopy(current.data, next, buffer, offset, part);
        next += part;
        return part;
    }

    /** Doesn't interrupt the thread, because that would also close the file for others who read from it. */
    @Override
    public void close() {
        isClosed = true;
        full.drainTo(empty);
    }
}
