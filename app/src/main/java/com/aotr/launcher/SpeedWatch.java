package com.aotr.launcher;

import com.aotr.launcher.core.FrameCounter;
import com.aotr.launcher.core.SpeedLog;
import com.aotr.launcher.core.ThreadLoad;
import com.winlator.core.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Looks at the running game and the device, for the log: how busy the game's threads are, how fast the processor
 * may run, and how much the game reads. All of it comes from files that Linux makes up when they are read.
 */
final class SpeedWatch {
    private static final String GAME = "game.dat";
    private static final int SEARCH_EVERY = 5;
    private static final String GRAPHICS = "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage";

    private final ThreadLoad.Meter threads = new ThreadLoad.Meter();
    private int program = -1, waited = SEARCH_EVERY;
    private long reads = -1, bytesRead = -1;
    private boolean knowsGraphics = true;

    /** Null while the game isn't running. Call this about once a second. */
    SpeedLog.Second look(FrameCounter frames) {
        if (program < 0 && ++waited >= SEARCH_EVERY) {
            waited = 0;
            program = findGame();
        }
        if (program < 0) return null;
        SpeedLog.Second second = new SpeedLog.Second();
        long now = System.nanoTime();
        List<String> lines = new ArrayList<>();
        String[] ids = new File("/proc/" + program + "/task").list();
        if (ids != null) for (String id : ids) {
            String line = read("/proc/" + program + "/task/" + id + "/stat");
            if (line != null) lines.add(line);
        }
        if (lines.isEmpty()) {
            program = -1;
            return null;
        }
        second.frames = frames.take(now);
        second.threads = threads.update(lines, now);
        if (!second.threads.isEmpty()) {
            second.clock = readClock(second.threads.get(0).core, "scaling_cur_freq");
            second.allowedClock = readClock(second.threads.get(0).core, "scaling_max_freq");
        }
        second.graphicsPercent = readGraphics();
        addReads(second);
        return second;
    }

    private static int findGame() {
        String[] ids = new File("/proc").list((folder, name) -> Character.isDigit(name.charAt(0)));
        if (ids != null) for (String id : ids) {
            String command = read("/proc/" + id + "/cmdline");
            if (command != null && command.contains(GAME)) return Integer.parseInt(id);
        }
        return -1;
    }

    /** In MHz, or -1 if the device doesn't tell. */
    static int readClock(int core, String which) {
        int kilohertz = FileUtils.readInt("/sys/devices/system/cpu/cpu" + core + "/cpufreq/" + which);
        return kilohertz > 0 ? kilohertz / 1000 : -1;
    }

    /**
     * How fast the device lets its fastest core run now, and how fast it could be, in MHz. They differ while it
     * saves power or is too hot. Null if the device doesn't tell.
     */
    static int[] readLimit() {
        int allowed = -1, possible = -1;
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) {
            allowed = Math.max(allowed, readClock(i, "scaling_max_freq"));
            possible = Math.max(possible, readClock(i, "cpuinfo_max_freq"));
        }
        return allowed > 0 && possible > 0 ? new int[]{allowed, possible} : null;
    }

    private int readGraphics() {
        String text = knowsGraphics ? read(GRAPHICS) : null;
        try {
            if (text != null) return Integer.parseInt(text.replace('%', ' ').trim());
        }
        catch (NumberFormatException e) {
            // Not a number after all
        }
        knowsGraphics = false;
        return -1;
    }

    private void addReads(SpeedLog.Second second) {
        String text = read("/proc/" + program + "/io");
        if (text == null) return;
        long newReads = -1, newBytes = -1;
        for (String line : text.split("\n")) {
            if (line.startsWith("syscr: ")) newReads = Long.parseLong(line.substring(7).trim());
            else if (line.startsWith("rchar: ")) newBytes = Long.parseLong(line.substring(7).trim());
        }
        if (reads >= 0 && newReads >= reads) {
            second.reads = newReads - reads;
            second.bytesRead = newBytes - bytesRead;
        }
        reads = newReads;
        bytesRead = newBytes;
    }

    private static String read(String path) {
        try {
            return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
        }
        catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
