package com.aotr.launcher.core;

/** Notes down when the game shows a new picture, for {@link SpeedLog}. */
public final class FrameCounter {
    /** What happened since the last look. */
    public static final class Count {
        /** New pictures. */
        public final int frames;
        /** The longest time without a new one. It may still be going on, and may have begun before. */
        public final int longestStopMs;
        public final int elapsedMs;

        Count(int frames, long longestStop, long elapsed) {
            this.frames = frames;
            longestStopMs = toMillis(longestStop);
            elapsedMs = toMillis(elapsed);
        }

        private static int toMillis(long nanos) {
            return (int)Math.min(Integer.MAX_VALUE, (nanos + 500000) / 1000000);
        }
    }

    private int frames;
    private long lastFrame, longestStop, lastLook;
    private boolean started;

    /** A new picture is on the screen. The time is that of System.nanoTime. */
    public synchronized void add(long now) {
        if (started) longestStop = Math.max(longestStop, now - lastFrame);
        else lastLook = now;
        started = true;
        lastFrame = now;
        frames++;
    }

    /** What happened since the last call. Null until there is a first picture. */
    public synchronized Count take(long now) {
        if (!started) return null;
        Count count = new Count(frames, Math.max(longestStop, now - lastFrame), now - lastLook);
        frames = 0;
        longestStop = 0;
        lastLook = now;
        return count;
    }
}
