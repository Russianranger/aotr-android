package com.aotr.launcher.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

public class WinePatchTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** The library itself isn't here, only what is in the places that change. */
    private static final int[] PLACES = {0x21800, 0x2060b};
    private static final int[][] BEFORE = {{0x48, 0x8b, 0x74, 0x24, 0x10}, {0x48, 0x8d, 0x35, 0x3b, 0x38}};

    @Test
    public void leavesOtherLibrariesAlone() throws IOException {
        File library = folder.newFile();
        assertFalse(WinePatch.apply(library, true));
        byte[] data = new byte[600976];
        for (int i = 0; i < PLACES.length; i++) for (int j = 0; j < BEFORE[i].length; j++) data[PLACES[i] + j] = (byte)BEFORE[i][j];
        Files.write(library.toPath(), data);
        assertFalse(WinePatch.apply(library, true));
        assertArrayEquals(data, Files.readAllBytes(library.toPath()));
        assertFalse(WinePatch.apply(new File(folder.getRoot(), "missing/ntdll.so"), true));
    }

    @Test
    public void changesTheRealLibraryOnce() throws Exception {
        // Only on a computer that has it: see tools/prepare_engine.py
        String path = System.getenv("WINE_NTDLL");
        if (path == null) return;
        File library = folder.newFile();
        Files.write(library.toPath(), Files.readAllBytes(new File(path).toPath()));
        byte[] before = Files.readAllBytes(library.toPath());
        assertTrue(WinePatch.apply(library, true));
        byte[] after = Files.readAllBytes(library.toPath());
        assertEquals(before.length, after.length);
        int changed = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) changed++;
        assertTrue(Integer.toString(changed), changed > 50 && changed <= 103);
        assertTrue(WinePatch.apply(library, true));
        assertTrue(Arrays.equals(after, Files.readAllBytes(library.toPath())));

        // The game moved to storage that tells upper and lower case apart, and back again
        assertTrue(WinePatch.apply(library, false));
        byte[] other = Files.readAllBytes(library.toPath());
        assertEquals(".ciopfs", new String(other, 0x73e44, 7, StandardCharsets.US_ASCII));
        assertEquals(0, after[0x73e45]);
        assertTrue(WinePatch.apply(library, true));
        assertTrue(Arrays.equals(after, Files.readAllBytes(library.toPath())));
        String copy = System.getenv("WINE_NTDLL_PATCHED");
        if (copy != null) Files.write(new File(copy).toPath(), after);
    }
}
