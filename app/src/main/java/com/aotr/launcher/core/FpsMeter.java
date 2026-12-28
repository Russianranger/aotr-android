package com.aotr.launcher.core;

import java.util.Locale;

/** Adds up what the frame counter sees, for a line in the log every minute. */
public final class FpsMeter {
    /** A bit less than 30, because half a second at 30 FPS can also hold 14 frames. */
    private static final int SLOW = 27;
    /** After a longer gap the game wasn't slow, it was paused. */
    private static final long LONGEST_GAP_MS = 5000;

    private long frames, millis, slowMillis;
    private float lowest;

    /** So many frames were drawn in that time, which should be about half a second. */
    public synchronized void add(int newFrames, long newMillis) {
        if (newMillis <= 0 || newMillis > LONGEST_GAP_MS) return;
        float fps = newFrames * 1000f / newMillis;
        lowest = millis == 0 ? fps : Math.min(lowest, fps);
        if (fps < SLOW) slowMillis += newMillis;
        frames += newFrames;
        millis += newMillis;
    }

    /** What was added since the last call, in words. Null if there was nothing. */
    public synchronized String take() {
        if (millis == 0) return null;
        String text = String.format(Locale.ENGLISH, "%.0f FPS on average, %.0f at the lowest, under %d for %.0f of %.0f s",
                                    frames * 1000f / millis, lowest, SLOW, slowMillis / 1000f, millis / 1000f);
        frames = millis = slowMillis = 0;
        return text;
    }
}
