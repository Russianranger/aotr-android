package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class FrameCounterTest {
    private static final long MS = 1000000;

    @Test
    public void countsPicturesAndTheLongestStop() {
        FrameCounter counter = new FrameCounter();
        assertNull(counter.take(0));
        long now = 5000 * MS;
        for (int i = 0; i < 30; i++) counter.add(now + i * 33 * MS);
        counter.add(now + 29 * 33 * MS + 43 * MS);
        FrameCounter.Count count = counter.take(now + 1000 * MS);
        assertEquals(31, count.frames);
        assertEquals(43, count.longestStopMs);
        assertEquals(1000, count.elapsedMs);
    }

    @Test
    public void noticesAStopThatGoesOn() {
        FrameCounter counter = new FrameCounter();
        counter.add(100 * MS);
        counter.take(200 * MS);
        FrameCounter.Count count = counter.take(1200 * MS);
        assertEquals(0, count.frames);
        assertEquals(1100, count.longestStopMs);
        counter.add(1700 * MS);
        count = counter.take(2200 * MS);
        assertEquals(1, count.frames);
        assertEquals(1600, count.longestStopMs);
        counter.add(2210 * MS);
        assertEquals(510, counter.take(2300 * MS).longestStopMs);
    }
}
