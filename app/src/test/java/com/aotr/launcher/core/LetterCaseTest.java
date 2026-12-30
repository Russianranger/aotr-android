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

public class LetterCaseTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void triesItOutAndLeavesNothingBehind() throws IOException {
        // Storage that ignores upper and lower case isn't there on the computers that run this, except for a Mac or Windows
        folder.newFolder("aotr");
        assertEquals(new File(folder.getRoot(), "AOTR").exists(), LetterCase.isIgnored(folder.getRoot()));
        assertArrayEquals(new String[]{"aotr"}, folder.getRoot().list());
        assertFalse(LetterCase.isIgnored(new File(folder.getRoot(), "missing")));

        // The same file under the other spelling, like on storage that ignores it
        assertTrue(new File(folder.getRoot(), ".AOTR-CASE").createNewFile());
        assertTrue(LetterCase.isIgnored(folder.getRoot()));
    }

    @Test
    public void removesTheMarkersFromOlderBuilds() throws IOException {
        folder.newFolder("aotr", "data", "sounds");
        folder.newFolder("rotwk", "version 2.01 beta");
        String[] marked = {".ciopfs", "aotr/.ciopfs", "aotr/data/.ciopfs", "aotr/data/sounds/.ciopfs", "rotwk/version 2.01 beta/.ciopfs"};
        for (String path : marked) assertTrue(path, new File(folder.getRoot(), path).createNewFile());
        assertTrue(new File(folder.getRoot(), "aotr/data/sounds/horn.wav").createNewFile());
        LetterCase.removeMarkers(folder.getRoot());
        for (String path : marked) assertFalse(path, new File(folder.getRoot(), path).exists());
        assertTrue(new File(folder.getRoot(), "aotr/data/sounds/horn.wav").isFile());

        // Only with the one at the top, which came first
        assertTrue(new File(folder.getRoot(), "aotr/.ciopfs").createNewFile());
        LetterCase.removeMarkers(folder.getRoot());
        assertTrue(new File(folder.getRoot(), "aotr/.ciopfs").isFile());
    }
}
