package com.aotr.launcher.core;

import org.tukaani.xz.LZMA2InputStream;
import org.tukaani.xz.LZMAInputStream;

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Unpacks the files of an installer made with Inno Setup. Files that are packed together can only be
 * unpacked one after another, so everything else happens at the same time: other threads read ahead,
 * check the contents and write them, and separate chunks are unpacked side by side.
 */
public final class SetupUnpacker {
    /** Gets the number of bytes unpacked so far, a few times per second. Returns false to stop. */
    public interface Progress {
        boolean update(long done);
    }

    /**
     * Unpacks LZMA, which takes nearly all of the time. The properties say how it was packed, and how much
     * memory it takes: one byte for version 2, or five for version 1.
     */
    public interface Lzma {
        InputStream open(InputStream packed, byte[] properties) throws IOException;
    }

    /** {@link NativeLzma} is faster. */
    public static final Lzma LZMA_IN_JAVA = (packed, properties) -> {
        int dictionary = (int)dictionarySize(properties);
        return properties.length == 1 ? new LZMA2InputStream(packed, dictionary) : new LZMAInputStream(packed, -1, properties[0], dictionary);
    };

    /** How the work was divided, and how long the threads waited for each other. Shows what slows it down. */
    static final class Report {
        /** In nanoseconds, of all threads together. */
        private final AtomicLong waitedForReading = new AtomicLong(), waitedForWriting = new AtomicLong(), waitedForUnpacking = new AtomicLong();
        private final AtomicLong creating = new AtomicLong(), checking = new AtomicLong(), writing = new AtomicLong(), closing = new AtomicLong();
        private final AtomicInteger blocks = new AtomicInteger();
        private volatile long dictionary;
        private int unpackers, writers;

        @Override
        public String toString() {
            return String.format(Locale.ENGLISH, "%d blocks, dictionary of %d MB. %d to unpack, waited %d s for reading and %d s for writing. "
                                 + "%d to write, waited %d s for unpacking, %d s creating files, %d s checking, %d s writing, %d s closing",
                                 blocks.get(), dictionary >> 20, unpackers, seconds(waitedForReading), seconds(waitedForWriting),
                                 writers, seconds(waitedForUnpacking), seconds(creating), seconds(checking), seconds(writing), seconds(closing));
        }

        private static long seconds(AtomicLong nanos) {
            return nanos.get() / 1_000_000_000;
        }

        /** Adds the time since then. Returns the time now. */
        private static long add(AtomicLong nanos, long since) {
            long now = System.nanoTime();
            nanos.addAndGet(now - since);
            return now;
        }
    }

    /** Has to be a multiple of {@link CallFilter#BLOCK}. */
    private static final int PIECE = 1 << 20;
    private static final int MOST_THREADS = 8;
    /** Reading ahead takes a thread and some memory, which only pays off for a long chunk. */
    private static final long LONG_CHUNK = 32 << 20;
    /** For the unpacked data that LZMA looks back at, of all threads together, in steps of 64 KB. */
    private static final int DICTIONARY_MEMORY = 1024 * 16;

    /** Some of the contents of a file, on the way from the thread that unpacks it to the one that writes it. */
    private static final class Piece {
        final byte[] data = new byte[PIECE];
        int length;
        Output output;
        boolean isLast;
    }

    /** A file that is being written. Only one thread works on each. */
    private final class Output {
        private final InstallPlan.Item item;
        private final List<File> targets = new ArrayList<>();
        private final List<OutputStream> streams = new ArrayList<>();
        private final BlockingQueue<Piece> writer;
        private MessageDigest digest;
        private long written;

        Output(InstallPlan.Item item, BlockingQueue<Piece> writer) {
            this.item = item;
            this.writer = writer;
        }

        void write(Piece piece) throws IOException {
            long time = System.nanoTime();
            if (digest == null) {
                digest = createDigest(item.location.hash.length);
                for (String path : item.paths) {
                    File target = locate(path);
                    targets.add(target);
                    streams.add(new FileOutputStream(target));
                }
                time = Report.add(report.creating, time);
            }
            if (item.location.callsAreAbsolute) CallFilter.undo(piece.data, piece.length, (int)written);
            digest.update(piece.data, 0, piece.length);
            if (piece.isLast && !Arrays.equals(digest.digest(), item.location.hash)) {
                throw new IOException("The installer is damaged: " + item.paths.get(0));
            }
            time = Report.add(report.checking, time);
            for (OutputStream stream : streams) stream.write(piece.data, 0, piece.length);
            written += piece.length;
            time = Report.add(report.writing, time);
            if (!piece.isLast) return;

            close();
            for (File target : targets) target.setLastModified(item.location.timeInMillis());
            Report.add(report.closing, time);
        }

        void close() throws IOException {
            for (OutputStream stream : streams) stream.close();
            streams.clear();
        }
    }

    private final InnoSetup setup;
    private final InstallPlan plan;
    private final File root;
    private final Lzma lzma;
    private final InnoSlices slices;
    private final Map<String, File> folders = new HashMap<>();
    private final BlockingQueue<Piece> empty;
    private final List<BlockingQueue<Piece>> writers = new ArrayList<>();
    private final List<Thread> threads = new ArrayList<>();
    private final AtomicInteger nextChunk = new AtomicInteger(), busyUnpackers = new AtomicInteger();
    private final AtomicLong done = new AtomicLong();
    private final Semaphore dictionaryMemory = new Semaphore(DICTIONARY_MEMORY, true);
    private final Report report = new Report();
    private volatile Throwable problem;
    private volatile boolean isStopped;

    private SetupUnpacker(InnoSetup setup, InstallPlan plan, File root, Lzma lzma, int processors) {
        this.setup = setup;
        this.plan = plan;
        this.root = root;
        this.lzma = lzma;
        slices = new InnoSlices(setup);
        folders.put("", root);

        int unpackers = Math.max(1, Math.min(Math.min(processors, MOST_THREADS), plan.chunks.size()));
        int writers = Math.max(2, Math.min(processors, MOST_THREADS) / 2);
        for (int i = 0; i < writers; i++) this.writers.add(new LinkedBlockingQueue<>());
        empty = new ArrayBlockingQueue<>(4 * writers + 2 * unpackers);
        while (empty.remainingCapacity() > 0) empty.add(new Piece());
        busyUnpackers.set(unpackers);
        report.unpackers = unpackers;
        report.writers = writers;
        for (int i = 0; i < unpackers; i++) {
            Thread unpacker = new Thread(() -> run(this::unpackChunks), "Unpacker " + i);
            // The others wait for this most of the time
            unpacker.setPriority(Thread.MAX_PRIORITY);
            threads.add(unpacker);
        }
        for (BlockingQueue<Piece> writer : this.writers) threads.add(new Thread(() -> run(() -> write(writer)), "Writer"));
    }

    /** Unpacks everything in the plan into a folder. If this fails or is stopped, a part of the files is there. */
    public static Report unpack(InnoSetup setup, InstallPlan plan, File root, Lzma lzma, int processors, Progress progress) throws IOException {
        if (setup.compression == InnoSetup.Compression.ZSTD) throw new InnoSetup.UnknownFormat("Zstandard");
        for (InstallPlan.Chunk chunk : plan.chunks) if (chunk.start().isEncrypted) throw new InnoSetup.UnknownFormat("encrypted");
        SetupUnpacker unpacker = new SetupUnpacker(setup, plan, root, lzma, processors);
        unpacker.run(progress);
        return unpacker.report;
    }

    private void run(Progress progress) throws IOException {
        for (String folder : plan.folders) createFolder(folder);
        createFolder("");
        for (Thread thread : threads) thread.start();
        boolean wasStopped = false;
        try {
            for (Thread thread : threads) while (thread.isAlive()) {
                thread.join(200);
                if (!progress.update(done.get())) {
                    wasStopped = true;
                    stop();
                }
            }
            // The last ones can finish between two looks
            if (!progress.update(done.get())) wasStopped = true;
        }
        catch (InterruptedException e) {
            wasStopped = true;
            stop();
        }
        finally {
            slices.close();
        }
        if (problem instanceof IOException) throw (IOException)problem;
        if (problem != null) throw new IOException(problem.toString(), problem);
        if (wasStopped) throw new InterruptedIOException();
    }

    private interface Step {
        void run() throws IOException, InterruptedException;
    }

    /** Runs one thread's work. A problem in one of them stops all of them. */
    private void run(Step step) {
        try {
            step.run();
        }
        catch (InterruptedException e) {
            // Another thread stopped this one
        }
        catch (Throwable e) {
            // Also errors such as too little memory: a thread that simply ends would leave the others waiting
            synchronized (this) {
                if (problem == null && !isStopped) problem = e;
            }
            stop();
        }
    }

    private void stop() {
        isStopped = true;
        for (Thread thread : threads) if (thread != Thread.currentThread()) thread.interrupt();
    }

    private void unpackChunks() throws IOException, InterruptedException {
        int number;
        while ((number = nextChunk.getAndIncrement()) < plan.chunks.size()) unpackChunk(plan.chunks.get(number));
        // The last one to finish sends the writers home
        if (busyUnpackers.decrementAndGet() == 0) for (BlockingQueue<Piece> writer : writers) writer.put(new Piece());
    }

    private void unpackChunk(InstallPlan.Chunk chunk) throws IOException, InterruptedException {
        boolean isLong = chunk.start().chunkSize > LONG_CHUNK;
        try (InputStream packed = isLong ? new ReadAhead(slices.read(chunk.start()), report.waitedForReading) : slices.read(chunk.start())) {
            byte[] properties = readProperties(chunk, packed);
            if (properties == null) {
                try (InputStream in = open(chunk, packed)) {
                    unpackFiles(chunk, in);
                }
                return;
            }
            report.dictionary = Math.max(report.dictionary, dictionarySize(properties));
            // Nothing looks back further than the start of the chunk
            limitDictionary(properties, chunk.unpackedSize());
            int memory = (int)(dictionarySize(properties) + 0xffff >> 16);
            if (memory > DICTIONARY_MEMORY) throw new InnoSetup.UnknownFormat("dictionary of " + dictionarySize(properties));
            dictionaryMemory.acquire(memory);
            try (InputStream in = lzma.open(properties.length == 1 ? new BlockCounter(packed, report.blocks) : packed, properties)) {
                unpackFiles(chunk, in);
            }
            finally {
                dictionaryMemory.release(memory);
            }
        }
    }

    private void unpackFiles(InstallPlan.Chunk chunk, InputStream in) throws IOException, InterruptedException {
        long position = 0;
        byte[] skipped = null;
        for (InstallPlan.Item item : chunk.items) {
            // Files that aren't needed
            while (position < item.location.offset) {
                if (skipped == null) skipped = new byte[1 << 16];
                position += read(in, skipped, (int)Math.min(skipped.length, item.location.offset - position));
            }
            BlockingQueue<Piece> writer = writers.get(0);
            for (BlockingQueue<Piece> other : writers) if (other.size() < writer.size()) writer = other;
            Output output = new Output(item, writer);
            long left = item.location.size;
            do {
                Piece piece = take(empty, report.waitedForWriting);
                piece.length = read(in, piece.data, (int)Math.min(PIECE, left));
                left -= piece.length;
                piece.output = output;
                piece.isLast = left == 0;
                writer.put(piece);
            }
            while (left > 0);
            position = item.location.offset + item.location.size;
        }
    }

    /** Takes the next one from a queue, and adds up how long that took. */
    static <T> T take(BlockingQueue<T> queue, AtomicLong waited) throws InterruptedException {
        T next = queue.poll();
        if (next != null) return next;
        long start = System.nanoTime();
        next = queue.take();
        waited.addAndGet(System.nanoTime() - start);
        return next;
    }

    /** Fills the first bytes of the buffer, all of them. */
    private static int read(InputStream in, byte[] buffer, int count) throws IOException {
        int done = 0;
        while (done < count) {
            int read = in.read(buffer, done, count - done);
            if (read == -1) throw new EOFException("The installer is damaged");
            done += read;
        }
        return count;
    }

    /** LZMA starts with one byte or five, which say how far back it looks. Null for anything else. */
    private byte[] readProperties(InstallPlan.Chunk chunk, InputStream packed) throws IOException {
        boolean version2 = setup.compression == InnoSetup.Compression.LZMA2;
        if (!chunk.start().isCompressed || !version2 && setup.compression != InnoSetup.Compression.LZMA) return null;
        byte[] properties = new byte[version2 ? 1 : 5];
        read(packed, properties, properties.length);
        return properties;
    }

    /** Changes the properties so that they ask for less memory, if this much is enough. */
    static void limitDictionary(byte[] properties, long enough) {
        enough = Math.max(1 << 16, enough);
        if (dictionarySize(properties) <= enough) return;
        if (properties.length == 5) ByteBuffer.wrap(properties).order(ByteOrder.LITTLE_ENDIAN).putInt(1, (int)enough);
        else while (dictionarySize(new byte[]{(byte)(properties[0] - 1)}) >= enough) properties[0]--;
    }

    static long dictionarySize(byte[] properties) {
        if (properties.length == 1) return (2L | properties[0] & 1) << (properties[0] / 2 + 11);
        return ByteBuffer.wrap(properties).order(ByteOrder.LITTLE_ENDIAN).getInt(1) & 0xffffffffL;
    }

    private InputStream open(InstallPlan.Chunk chunk, InputStream packed) throws IOException {
        if (!chunk.start().isCompressed) return packed;
        switch (setup.compression) {
            case ZLIB:
                return new InflaterInputStream(packed, new Inflater(), 1 << 16) {
                    @Override
                    public void close() throws IOException {
                        super.close();
                        inf.end();
                    }
                };
            case BZIP2:
                return new BZip2CompressorInputStream(packed);
            default:
                return packed;
        }
    }

    private void write(BlockingQueue<Piece> writer) throws IOException, InterruptedException {
        List<Output> open = new ArrayList<>();
        try {
            while (true) {
                Piece piece = take(writer, report.waitedForUnpacking);
                if (piece.output == null) return;
                if (!open.contains(piece.output)) open.add(piece.output);
                piece.output.write(piece);
                if (piece.isLast) open.remove(piece.output);
                done.addAndGet((long)piece.length * piece.output.item.paths.size());
                piece.output = null;
                empty.put(piece);
            }
        }
        finally {
            for (Output output : open) output.close();
        }
    }

    /** The file for a path such as aotr/data/ini/object.ini. Makes sure that its folder is there. */
    private File locate(String path) throws IOException {
        int slash = path.lastIndexOf('/');
        return new File(createFolder(slash == -1 ? "" : path.substring(0, slash)), path.substring(slash + 1));
    }

    /** Windows ignores upper and lower case, so data and Data are the same folder. */
    private synchronized File createFolder(String path) throws IOException {
        String key = path.toLowerCase(Locale.ENGLISH);
        File folder = folders.get(key);
        if (folder != null && !path.isEmpty()) return folder;
        folder = path.isEmpty() ? root : locate(path);
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) throw new IOException("Can't create " + folder);
        folders.put(key, folder);
        return folder;
    }

    private static MessageDigest createDigest(int length) {
        try {
            return MessageDigest.getInstance(length == 20 ? "SHA-1" : "SHA-256");
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
