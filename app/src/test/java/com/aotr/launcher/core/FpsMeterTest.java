package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class FpsMeterTest {
    @Test
    public void sumsUpAMinute() {
        FpsMeter meter = new FpsMeter();
        assertNull(meter.take());
        for (int i = 0; i < 112; i++) meter.add(20, 500);
        for (int i = 0; i < 8; i++) meter.add(10, 500);
        assertEquals("39 FPS on average, 20 at the lowest, under 27 for 4 of 60 s", meter.take());
        assertNull(meter.take());
        meter.add(15, 500);
        meter.add(14, 500);
        assertEquals("29 FPS on average, 28 at the lowest, under 27 for 0 of 1 s", meter.take());
    }

    @Test
    public void leavesPausesOut() {
        FpsMeter meter = new FpsMeter();
        meter.add(1, 60000);
        meter.add(0, 0);
        assertNull(meter.take());
        meter.add(30, 500);
        meter.add(3, 45000);
        assertEquals("60 FPS on average, 60 at the lowest, under 27 for 0 of 1 s", meter.take());
    }
}
