package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

public class GameFinderTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private File internal;
    private File card;

    @Before
    public void createStorage() throws IOException {
        internal = temp.newFolder("internal");
        card = temp.newFolder("card");
        assertTrue(new File(internal, "Download/photos").mkdirs());
    }

    private static File game(File folder) throws IOException {
        assertTrue(new File(folder, "aotr").mkdirs());
        assertTrue(new File(folder, "bfme2").mkdir());
        assertTrue(new File(folder, "rotwk").mkdir());
        assertTrue(new File(folder, "rotwk/game.dat").createNewFile());
        assertTrue(new File(folder, "rotwk/lotrbfme2ep1.exe").createNewFile());
        return folder;
    }

    @Test
    public void findsAGameInAFolderOfFolders() throws IOException {
        File game = game(new File(internal, "Games/Windows/AotR"));
        assertEquals(game, GameFinder.find(Arrays.asList(internal, card)));
    }

    @Test
    public void searchesTheCardToo() throws IOException {
        File game = game(new File(card, "AotR"));
        assertEquals(game, GameFinder.find(Arrays.asList(internal, card)));
    }

    @Test
    public void prefersTheCopyNearestTheTop() throws IOException {
        game(new File(internal, "a/b/c"));
        File near = game(new File(internal, "z"));
        assertEquals(near, GameFinder.find(Collections.singletonList(internal)));
    }

    @Test
    public void skipsIncompleteCopiesHiddenFoldersAndOtherApps() throws IOException {
        File broken = game(new File(internal, "broken"));
        assertTrue(new File(broken, "rotwk/game.dat").delete());
        game(new File(internal, ".trash/AotR"));
        game(new File(internal, "Android/data/other/AotR"));
        assertNull(GameFinder.find(Arrays.asList(internal, card)));
    }

    @Test
    public void findsTheInstallerIfThereIsNoCopy() throws IOException {
        File installer = new File(card, "LoTRBFME");
        assertTrue(installer.mkdir());
        assertTrue(new File(installer, "AotR_Standalone_9.2.0_Installer.exe").createNewFile());
        assertEquals(installer, GameFinder.find(Arrays.asList(internal, card)));

        File unfinished = game(new File(internal, "Age of the Ring"));
        assertTrue(new File(unfinished, "unins000.dat").createNewFile());
        assertEquals("Not the half-installed copy", installer, GameFinder.find(Arrays.asList(internal, card)));

        File game = game(new File(internal, "a/b/c"));
        assertEquals("A copy wins, even further down", game, GameFinder.find(Arrays.asList(internal, card)));
    }

    @Test
    public void prefersACopyThatIsReady() throws IOException {
        assertTrue(new File(card, "LoTRBFME").mkdir());
        assertTrue(new File(card, "LoTRBFME/AotR_Standalone_10.1.0_Installer.exe").createNewFile());
        File almostReady = game(new File(internal, "Age of the Ring 2"));
        assertTrue(new File(almostReady, "rotwk/game.dat").delete());
        assertTrue(new File(almostReady, "AotR_Launcher.exe").createNewFile());
        assertEquals("Rather than the installer", almostReady, GameFinder.find(Arrays.asList(card, internal)));

        File ready = game(new File(internal, "a/b/c"));
        assertEquals(ready, GameFinder.find(Arrays.asList(card, internal)));
    }

    @Test
    public void copesWithAPlaceThatIsGone() {
        assertNull(GameFinder.find(Collections.singletonList(new File(internal, "missing"))));
        assertNull(GameFinder.find(Collections.<File>emptyList()));
    }
}
