package com.aotr.launcher.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tells how fast the game runs, and what holds it up when it is slow: one line for each second, and a summary of
 * them every minute. The engine draws at most 30 pictures a second, and does nearly everything in one thread.
 */
public final class SpeedLog {
    /** What the columns of {@link Second#toString} are. */
    public static final String COLUMNS = "pictures, longest stop in ms, game's busiest thread in %, its core, MHz now, MHz allowed, other busy threads in %, "
                                         + "graphics chip in %, reads, KB read";
    /** A bit less than 30, because a second at 30 FPS can also hold 29 pictures. */
    private static final int SLOW = 27;
    /** After a longer stop the game wasn't slow, it was paused or behind another app. */
    private static final int LONGEST_STOP_MS = 5000;

    /** What a look at the game and the device showed. Numbers that the device doesn't tell are -1. */
    public static final class Second {
        public FrameCounter.Count frames;
        public List<ThreadLoad> threads = new ArrayList<>();
        /** In MHz, for the core that the busiest thread ran on. */
        public int clock = -1, allowedClock = -1;
        public int graphicsPercent = -1;
        public long reads = -1, bytesRead = -1;

        boolean isDrawing() {
            return frames != null && frames.elapsedMs > 0 && frames.longestStopMs <= LONGEST_STOP_MS;
        }

        float fps() {
            return frames.frames * 1000f / frames.elapsedMs;
        }

        /** The values in the order of {@link #COLUMNS}. */
        @Override
        public String toString() {
            ThreadLoad busiest = threads.isEmpty() ? null : threads.get(0);
            StringBuilder others = new StringBuilder();
            for (int i = 1; i < Math.min(4, threads.size()); i++) {
                if (threads.get(i).percent >= 3) others.append(i > 1 ? "+" : "").append(threads.get(i).name.replace(' ', '_')).append(':').append(threads.get(i).percent);
            }
            return (frames == null ? "- -" : Math.round(fps()) + " " + frames.longestStopMs)
                   + " " + (busiest == null ? "- -" : busiest.percent + " " + busiest.core)
                   + " " + orDash(clock) + " " + orDash(allowedClock) + " " + (others.length() == 0 ? "-" : others)
                   + " " + orDash(graphicsPercent) + " " + orDash(reads) + " " + (bytesRead < 0 ? "-" : bytesRead / 1024);
        }

        private static String orDash(long value) {
            return value < 0 ? "-" : Long.toString(value);
        }
    }

    private final List<Second> minute = new ArrayList<>();

    public void add(Second second) {
        minute.add(second);
    }

    /** Sums up what was added since the last call. Null if the game drew nothing. */
    public String takeSummary() {
        List<Second> drawing = new ArrayList<>(), slow = new ArrayList<>();
        long frames = 0, millis = 0, slowMillis = 0;
        float lowest = Float.MAX_VALUE;
        int longestStop = 0;
        for (Second second : minute) {
            if (!second.isDrawing()) continue;
            drawing.add(second);
            frames += second.frames.frames;
            millis += second.frames.elapsedMs;
            lowest = Math.min(lowest, second.fps());
            longestStop = Math.max(longestStop, second.frames.longestStopMs);
            if (second.fps() >= SLOW) continue;
            slow.add(second);
            slowMillis += second.frames.elapsedMs;
        }
        minute.clear();
        if (drawing.isEmpty()) return null;
        String text = String.format(Locale.ENGLISH, "%.0f FPS on average, %.0f at the lowest, under %d for %.0f of %.0f s, longest stop %.1f s",
                                    frames * 1000f / millis, lowest, SLOW, slowMillis / 1000f, millis / 1000f, longestStop / 1000f);
        text += describeLoad(drawing, "");
        if (!slow.isEmpty() && slow.size() < drawing.size()) text += describeLoad(slow, " while slow");
        return text;
    }

    private static String describeLoad(List<Second> seconds, String when) {
        Map<Integer, Integer> cores = new TreeMap<>();
        int count = 0, percent = 0, clock = 0, allowed = 0, graphics = 0, graphicsCount = 0;
        long reads = 0;
        for (Second second : seconds) {
            if (second.graphicsPercent >= 0) {
                graphics += second.graphicsPercent;
                graphicsCount++;
            }
            if (second.threads.isEmpty()) continue;
            ThreadLoad busiest = second.threads.get(0);
            count++;
            percent += busiest.percent;
            clock += Math.max(0, second.clock);
            allowed = Math.max(allowed, second.allowedClock);
            reads += Math.max(0, second.reads);
            cores.merge(busiest.core, 1, Integer::sum);
        }
        if (count == 0) return "";
        int core = -1, most = 0;
        for (Map.Entry<Integer, Integer> entry : cores.entrySet()) {
            if (entry.getValue() > most) {
                core = entry.getKey();
                most = entry.getValue();
            }
        }
        String text = String.format(Locale.ENGLISH, "; game%s: %d%% of a core, mostly core %d, at %.2f GHz", when, percent / count, core, clock / 1000f / count);
        if (allowed > 0) text += String.format(Locale.ENGLISH, " of %.2f allowed", allowed / 1000f);
        if (graphicsCount > 0) text += ", graphics chip " + graphics / graphicsCount + "%";
        return text + ", " + reads / count + " reads a second";
    }
}
