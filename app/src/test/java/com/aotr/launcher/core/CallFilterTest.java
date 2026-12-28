package com.aotr.launcher.core;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class CallFilterTest {
    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) result[i] = (byte)values[i];
        return result;
    }

    @Test
    public void makesCallsRelativeAgain() {
        // A call at position 1 to 0x123456, counted from the end of the instruction at position 6
        byte[] data = bytes(0x90, 0xe8, 0x56, 0x34, 0x12, 0x00, 0x90, 0x90, 0x90, 0x90);
        CallFilter.undo(data, data.length, 0);
        assertArrayEquals(bytes(0x90, 0xe8, 0x50, 0x34, 0x12, 0x00, 0x90, 0x90, 0x90, 0x90), data);
    }

    @Test
    public void knowsBackwardJumpsAndLaterBlocks() {
        byte[] data = bytes(0xe9, 0x00, 0x00, 0x01, 0x00, 0x90, 0x90, 0x90, 0x90);
        CallFilter.undo(data, data.length, 0x10000);
        // From 0x10005 back to 0x010000 is -5
        assertArrayEquals(bytes(0xe9, 0xfb, 0xff, 0xff, 0xff, 0x90, 0x90, 0x90, 0x90), data);
    }

    @Test
    public void leavesOtherBytesAlone() {
        byte[] data = bytes(0xe8, 0x56, 0x34, 0x12, 0x77, 0x90, 0xe8, 0x00, 0x00, 0x00);
        byte[] before = data.clone();
        CallFilter.undo(data, data.length, 0);
        assertArrayEquals(before, data);
    }
}
