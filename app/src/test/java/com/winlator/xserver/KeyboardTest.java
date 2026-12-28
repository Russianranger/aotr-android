package com.winlator.xserver;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class KeyboardTest {
    private final Keyboard keyboard = Keyboard.createKeyboard(null);

    @Test
    public void tableHoldsTwoKeysymsForEveryKey() {
        int[] table = keyboard.getKeysyms(Keyboard.MIN_KEYCODE, Keyboard.KEYS_COUNT);
        assertEquals(Keyboard.KEYS_COUNT * Keyboard.KEYSYMS_PER_KEYCODE, table.length);
        int a = (XKeycode.KEY_A.id - Keyboard.MIN_KEYCODE) * Keyboard.KEYSYMS_PER_KEYCODE;
        assertEquals('a', table[a]);
        assertEquals('A', table[a + 1]);
    }

    @Test
    public void oneKeyCanBeAskedFor() {
        assertArrayEquals(new int[]{'q', 'Q'}, keyboard.getKeysyms(XKeycode.KEY_Q.id, 1));
    }

    @Test
    public void lastKeyIsEmpty() {
        assertArrayEquals(new int[2], keyboard.getKeysyms(Keyboard.MAX_KEYCODE, 1));
    }
}
