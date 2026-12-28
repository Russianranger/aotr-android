package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;

public class GameDriveTest {
    private static final File GAME = new File("/storage/1A2B-3C4D/Age of the Ring");

    @Test
    public void addsTheGameAndKeepsTheOtherDrives() {
        assertEquals(
            "D:/storage/emulated/0/DownloadE:/data/data/com.aotr.app/storageG:/storage/1A2B-3C4D/Age of the Ring",
            GameDrive.withGame("D:/storage/emulated/0/DownloadE:/data/data/com.aotr.app/storage", GAME));
    }

    @Test
    public void replacesTheFolderFromLastTime() {
        assertEquals(
            "D:/storage/emulated/0/DownloadZ:/tmpG:/storage/1A2B-3C4D/Age of the Ring",
            GameDrive.withGame("D:/storage/emulated/0/DownloadG:/old folderZ:/tmp", GAME));
        String once = GameDrive.withGame("D:/d", GAME);
        assertEquals(once, GameDrive.withGame(once, GAME));
    }

    @Test
    public void addsAndRemovesAnotherDrive() {
        String game = GameDrive.withGame("D:/d", GAME);
        String both = GameDrive.with(game, "I", new File("/storage/1A2B-3C4D/LoTRBFME"));
        assertEquals("D:/dG:/storage/1A2B-3C4D/Age of the RingI:/storage/1A2B-3C4D/LoTRBFME", both);
        assertEquals(game, GameDrive.with(both, "I", null));
        assertEquals(game, GameDrive.with(game, "I", null));
    }

    @Test
    public void worksWithoutOtherDrives() {
        assertEquals("G:/storage/1A2B-3C4D/Age of the Ring", GameDrive.withGame("", GAME));
    }

    @Test
    public void buildsWindowsPaths() {
        assertEquals("G:\\", GameDrive.path());
        assertEquals("G:\\rotwk\\game.dat", GameDrive.path("rotwk", "game.dat"));
        assertEquals("G:\\rotwk\\", GameDrive.path("rotwk", ""));
    }

    @Test
    public void refusesAColonInThePath() {
        assertTrue(GameDrive.canHold(GAME));
        assertFalse(GameDrive.canHold(new File("/storage/emulated/0/AotR: v10")));
    }
}
