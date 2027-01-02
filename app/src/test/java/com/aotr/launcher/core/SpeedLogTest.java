package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public class SpeedLogTest {
    /** A second with so many pictures, and a stop of that length. */
    private static SpeedLog.Second second(int frames, int stop) {
        SpeedLog.Second second = new SpeedLog.Second();
        second.frames = new FrameCounter.Count(frames, stop * 1000000L, 1000000000L);
        return second;
    }

    private static void look(SpeedLog.Second second, int ticks, int core) {
        ThreadLoad.Meter meter = new ThreadLoad.Meter();
        String rest = " 0 0 0 20 0 1 0 1 1 1 1 1 1 0 0 0 0 0 0 0 0 0 0 17 " + core;
        meter.update(Arrays.asList("7 (game.dat) R 1 1 1 1 1 1 1 1 1 1 0" + rest, "8 (dxvk-cs) R 1 1 1 1 1 1 1 1 1 1 0" + rest), 0);
        second.threads = meter.update(Arrays.asList("7 (game.dat) R 1 1 1 1 1 1 1 1 1 1 " + ticks + rest,
                                                    "8 (dxvk-cs) R 1 1 1 1 1 1 1 1 1 1 " + ticks / 4 + rest), 1000000000L);
        second.clock = 2477;
        second.allowedClock = 2477;
        second.reads = ticks * 10L;
        second.bytesRead = 2048;
    }

    @Test
    public void sumsUpAMinute() {
        SpeedLog log = new SpeedLog();
        assertNull(log.takeSummary());
        for (int i = 0; i < 56; i++) {
            SpeedLog.Second second = second(30, 34);
            look(second, 60, 7);
            log.add(second);
        }
        for (int i = 0; i < 4; i++) {
            SpeedLog.Second second = second(10, 640);
            look(second, 100, 6);
            second.graphicsPercent = 40;
            log.add(second);
        }
        assertEquals("29 FPS on average, 10 at the lowest, under 27 for 4 of 60 s, longest stop 0.6 s"
                     + "; game: 62% of a core, mostly core 7, at 2.48 GHz of 2.48 allowed, graphics chip 40%, 626 reads a second"
                     + "; game while slow: 100% of a core, mostly core 6, at 2.48 GHz of 2.48 allowed, graphics chip 40%, 1000 reads a second", log.takeSummary());
        assertNull(log.takeSummary());
    }

    @Test
    public void leavesPausesOut() {
        SpeedLog log = new SpeedLog();
        log.add(new SpeedLog.Second());
        log.add(second(0, 60000));
        assertNull(log.takeSummary());
        log.add(second(30, 33));
        log.add(second(0, 5001));
        assertEquals("30 FPS on average, 30 at the lowest, under 27 for 0 of 1 s, longest stop 0.0 s", log.takeSummary());
    }

    @Test
    public void writesALineForEachSecond() {
        SpeedLog.Second second = second(28, 71);
        assertEquals("28 71 - - - - - - - -", second.toString());
        look(second, 88, 7);
        second.graphicsPercent = 35;
        assertEquals("28 71 88 7 2477 2477 dxvk-cs:22 35 880 2", second.toString());
        assertEquals("- - - - - - - - - -", new SpeedLog.Second().toString());
        assertEquals(SpeedLog.COLUMNS.split(", ").length, second.toString().split(" ").length);
    }
}
