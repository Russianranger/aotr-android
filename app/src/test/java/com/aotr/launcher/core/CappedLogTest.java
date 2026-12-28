package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

public class CappedLogTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void keepsTheBeginningAndTheEnd() throws Exception {
        File file = new File(folder.getRoot(), "log.txt");
        CappedLog log = new CappedLog(file, 1000);
        for (int i = 0; i < 1000; i++) log.add("", "Line " + i);
        // Not closed, as if Android had ended the app
        String text = CappedLog.read(file);
        assertTrue(text, text.startsWith("Line 0\nLine 1\n"));
        assertTrue(text, text.contains("Lines may be missing here"));
        assertTrue(text, text.endsWith("Line 998\nLine 999\n"));
        assertFalse(text, text.contains("Line 500\n"));
        assertTrue(text.length() < 3200);
        assertEquals(3, folder.getRoot().list().length);
        CappedLog.delete(file);
        assertEquals(0, folder.getRoot().list().length);
        assertNull(CappedLog.read(file));
    }

    @Test
    public void keepsAShortLogWhole() throws Exception {
        File file = new File(folder.getRoot(), "log.txt");
        try (CappedLog log = new CappedLog(file, 100)) {
            for (int i = 0; i < 25; i++) log.add("", "Line " + i);
        }
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < 25; i++) all.append("Line ").append(i).append('\n');
        assertEquals(all.toString(), CappedLog.read(file));
    }

    @Test
    public void countsLinesThatRepeat() throws Exception {
        File file = new File(folder.getRoot(), "log.txt");
        CappedLog log = new CappedLog(file, 10000);
        log.add("1 ", "start");
        for (int i = 0; i <= 123; i++) log.add("2 ", "err: again");
        log.add("3 ", "end");
        log.add("4 ", "end");
        log.add("5 ", "really");
        assertEquals("1 start\n2 err: again\n2 (the same 10 more times)\n2 (the same 100 more times)\n"
                     + "3 (the same 123 more times in all)\n3 end\n5 (the same 1 more times in all)\n5 really\n", CappedLog.read(file));
        log.close();
        log.add("6 ", "too late");
        assertFalse(CappedLog.read(file).contains("too late"));
    }

    @Test
    public void startsAgainFromNothing() throws Exception {
        File file = new File(folder.getRoot(), "log.txt");
        CappedLog log = new CappedLog(file, 50);
        for (int i = 0; i < 100; i++) log.add("", "Old line " + i);
        log = new CappedLog(file, 50);
        char[] letters = new char[5000];
        java.util.Arrays.fill(letters, 'x');
        log.add("", new String(letters));
        assertEquals(2002, CappedLog.read(file).length());
    }
}
