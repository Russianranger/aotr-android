package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

public class CaseMarkersTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** Storage that ignores upper and lower case isn't there on the computers that run this, so this imitates it. */
    private void ignoreCase() throws IOException {
        assertTrue(new File(folder.getRoot(), CaseMarkers.NAME.toUpperCase()).createNewFile());
    }

    private boolean isMarked(String path) {
        return new File(folder.getRoot(), path + "/" + CaseMarkers.NAME).isFile();
    }

    @Test
    public void marksEachFolder() throws IOException {
        ignoreCase();
        folder.newFolder("aotr", "data", "sounds");
        folder.newFolder("rotwk", "version 2.01 beta");
        folder.newFile("aotr/readme");
        assertTrue(CaseMarkers.add(folder.getRoot()));
        for (String path : Arrays.asList("", "aotr", "aotr/data", "aotr/data/sounds", "rotwk", "rotwk/version 2.01 beta")) {
            assertTrue(path, isMarked(path));
        }
        // Folders that came later
        folder.newFolder("aotr", "data", "maps");
        assertTrue(CaseMarkers.add(folder.getRoot()));
        assertTrue(isMarked("aotr/data/maps"));
    }

    @Test
    public void leavesOtherStorageAlone() throws IOException {
        folder.newFolder("aotr");
        // On a Mac or in Windows the storage does ignore it
        if (new File(folder.getRoot(), "AOTR").exists()) return;
        assertFalse(CaseMarkers.add(folder.getRoot()));
        CaseMarkers.create(folder.getRoot(), Arrays.asList("aotr/data"));
        assertEquals("[aotr]", Arrays.toString(folder.getRoot().list()));
    }

    @Test
    public void createsFoldersForAnInstaller() throws IOException {
        ignoreCase();
        folder.newFolder("rotwk");
        CaseMarkers.create(folder.getRoot(), Arrays.asList("aotr/data/sounds", "aotr/data/ini", "bfme2"));
        for (String path : Arrays.asList("", "aotr", "aotr/data", "aotr/data/sounds", "aotr/data/ini", "bfme2")) assertTrue(path, isMarked(path));
    }
}
