package com.aotr.launcher.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Installs the game by unpacking the mod's installer, instead of running it in Windows. It runs in one
 * thread, and others can ask how far it is, or stop it.
 */
public final class Unpacking {
    public enum State {
        RUNNING,
        DONE,
        STOPPED,
        /** There is too little space for the game. Nothing was unpacked. */
        NO_SPACE,
        FAILED
    }

    /** Tells Android's music and gallery apps to leave the game's sounds and pictures alone. */
    private static final String NO_MEDIA = ".nomedia";
    private static final long SECONDS_BEFORE_ESTIMATE = 10;

    public final File program;
    /** The folder for the game. If there is something in it, that gets deleted first. */
    public final File target;
    public final InstallPlan plan;
    private final InnoSetup setup;
    private final long started = System.nanoTime();
    private volatile State state = State.RUNNING;
    private volatile String problem;
    private volatile long unpackingSince, ended, done;
    private volatile boolean isStopped, isDeleting;
    private long secondsDeleting;
    private SetupUnpacker.Report report;

    public Unpacking(InnoSetup setup, InstallPlan plan, File target) {
        this.setup = setup;
        this.plan = plan;
        this.target = target;
        program = setup.program;
    }

    public State getState() {
        return state;
    }

    /** Why it failed, in the words of whatever failed. Null in the other states. */
    public String getProblem() {
        return problem;
    }

    /** True while it deletes what an unfinished installation left behind. That can take a while. */
    public boolean isDeleting() {
        return isDeleting;
    }

    /** The number of bytes that are in place. */
    public long getDone() {
        return done;
    }

    public int getPercent() {
        return plan.size == 0 ? 0 : (int)(done * 100 / plan.size);
    }

    /** How long the rest will take if it goes on like this, or -1 if it's too early to tell. */
    public long getSecondsLeft() {
        long since = unpackingSince;
        long seconds = since == 0 ? 0 : (System.nanoTime() - since) / 1_000_000_000;
        return seconds < SECONDS_BEFORE_ESTIMATE || done == 0 ? -1 : (long)((double)seconds / done * (plan.size - done));
    }

    public long getSecondsTaken() {
        return ((state == State.RUNNING ? System.nanoTime() : ended) - started) / 1_000_000_000;
    }

    public void stop() {
        isStopped = true;
    }

    /** Does all the work, and returns when it's over. The state says how it went. */
    public void run(SetupUnpacker.Lzma lzma, int processors) {
        State result;
        try {
            result = install(lzma, processors);
        }
        catch (InterruptedIOException e) {
            result = State.STOPPED;
        }
        catch (IOException | RuntimeException | Error e) {
            problem = e.getMessage() == null ? e.toString() : e.getMessage();
            result = State.FAILED;
        }
        ended = System.nanoTime();
        state = result;
    }

    private State install(SetupUnpacker.Lzma lzma, int processors) throws IOException {
        clear();
        if (target.getParentFile().getUsableSpace() < plan.size) {
            GameFolder.forgetUnfinished(target);
            target.delete();
            return State.NO_SPACE;
        }
        GameFolder.createUnfinished(target);
        create(new File(target, NO_MEDIA), new byte[0]);

        unpackingSince = System.nanoTime();
        report = SetupUnpacker.unpack(setup, plan, target, lzma, processors, (bytes) -> {
            done = bytes;
            return !isStopped;
        });
        done = plan.size;
        List<RegistryValue> registry = new ArrayList<>(plan.registry);
        registry.add(GameRegistry.version(setup.appVersion));
        create(new File(target, GameRegistry.EXPORT), GameRegistry.export(registry).getBytes(StandardCharsets.UTF_8));
        GameFolder.forgetUnfinished(target);
        return State.DONE;
    }

    /** Deletes what an earlier attempt left behind. */
    private void clear() throws IOException {
        File[] files = target.listFiles();
        if (files == null || files.length == 0) return;
        try {
            // So that the folder still counts as unfinished if something interrupts this
            GameFolder.createUnfinished(target);
        }
        catch (IOException e) {
            // The storage can be full until some files are gone
        }
        isDeleting = true;
        for (File file : files) if (!GameFolder.isSignOfUnfinished(file)) delete(file);
        isDeleting = false;
        secondsDeleting = getSecondsTaken();
    }

    private void delete(File file) throws IOException {
        if (isStopped) throw new InterruptedIOException();
        File[] files = file.listFiles();
        if (files != null) for (File inside : files) delete(inside);
        if (file.exists() && !file.delete()) throw new IOException("Can't delete " + file);
    }

    private static void create(File file, byte[] data) throws IOException {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
    }

    /** What there is to know about it afterwards, for a log that a player can send us. Holds no registry data. */
    public String describe() {
        StringBuilder text = new StringBuilder();
        text.append(program.getName()).append(": Inno Setup ").append(setup.version).append(", ").append(setup.compression)
            .append(", ").append(setup.appName).append(' ').append(setup.appVersion).append('\n');
        text.append(String.format(Locale.ENGLISH, "%d files, %.2f GB, in %d chunks%n", plan.files, plan.size / 1e9, plan.chunks.size()));
        for (String note : plan.notes) text.append("  ").append(note).append('\n');
        for (String file : plan.missing) text.append("  Not in the installer: ").append(file).append('\n');
        for (RegistryValue value : plan.registry) text.append("  Registry: ").append(value.key).append(" | ").append(value.name).append('\n');
        text.append(target).append(": ").append(state);
        if (problem != null) text.append(", ").append(problem);
        text.append(String.format(Locale.ENGLISH, "%n%.2f GB unpacked in %d:%02d", done / 1e9, getSecondsTaken() / 60, getSecondsTaken() % 60));
        if (secondsDeleting > 0) text.append(", with ").append(secondsDeleting).append(" s for deleting an unfinished installation");
        text.append('\n');
        if (report != null) text.append(report).append('\n');
        return text.toString();
    }
}
