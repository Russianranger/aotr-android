package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class GameFolderTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private File game;

    @Before
    public void createGame() throws IOException {
        game = temp.newFolder("Games", "Age of the Ring");
        assertTrue(new File(game, "aotr").mkdir());
        assertTrue(new File(game, "bfme2").mkdir());
        assertTrue(new File(game, "rotwk").mkdir());
        assertTrue(new File(game, "rotwk/game.dat").createNewFile());
        assertTrue(new File(game, "rotwk/lotrbfme2ep1.exe").createNewFile());
    }

    @Test
    public void findsTheGameInItsOwnFolder() {
        GameFolder found = GameFolder.inspect(game);
        assertTrue(found.isReady());
        assertEquals(game, found.root);
    }

    @Test
    public void findsTheGameFromTheFolderAroundIt() {
        assertEquals(game, GameFolder.inspect(game.getParentFile()).root);
    }

    @Test
    public void findsTheGameFromAFolderInsideIt() {
        for (String part : new String[]{"aotr", "bfme2", "rotwk"}) {
            GameFolder found = GameFolder.inspect(new File(game, part));
            assertTrue(part, found.isReady());
            assertEquals(part, game, found.root);
        }
    }

    @Test
    public void ignoresUpperAndLowerCase() {
        assertTrue(new File(game, "rotwk/game.dat").renameTo(new File(game, "rotwk/Game.DAT")));
        assertTrue(new File(game, "rotwk").renameTo(new File(game, "RotWK")));
        assertTrue(new File(game, "aotr").renameTo(new File(game, "AOTR")));
        assertTrue(GameFolder.inspect(game).isReady());
    }

    @Test
    public void saysWhichPartIsMissing() {
        assertTrue(new File(game, "bfme2").delete());
        assertEquals(GameFolder.Status.MISSING_BASE_GAME, GameFolder.inspect(game).status);
        assertTrue(new File(game, "aotr").delete());
        assertEquals(GameFolder.Status.MISSING_MOD, GameFolder.inspect(game).status);
        assertTrue(new File(game, "aotr").mkdir());
        assertTrue(new File(game, "rotwk/game.dat").delete());
        assertEquals(GameFolder.Status.MISSING_ENGINE, GameFolder.inspect(game).status);
    }

    @Test
    public void aFileNamedLikeAFolderDoesNotCount() throws IOException {
        assertTrue(new File(game, "bfme2").delete());
        assertTrue(new File(game, "bfme2").createNewFile());
        assertEquals(GameFolder.Status.MISSING_BASE_GAME, GameFolder.inspect(game).status);
    }

    @Test
    public void noticesTheModsOwnLauncher() throws IOException {
        assertFalse(GameFolder.inspect(game).hasUpdater);
        assertTrue(new File(game, "AotR_Launcher.exe").createNewFile());
        assertTrue(GameFolder.inspect(game).hasUpdater);
        assertTrue(GameFolder.inspect(new File(game, "rotwk")).hasUpdater);
    }

    @Test
    public void theModsLauncherCanGetTheEngine() throws IOException {
        // What the installer of version 10.1.0 leaves behind
        assertTrue(new File(game, "rotwk/game.dat").delete());
        assertTrue(new File(game, "AotR_Launcher.exe").createNewFile());
        GameFolder found = GameFolder.inspect(game.getParentFile());
        assertEquals(GameFolder.Status.NEEDS_DOWNLOAD, found.status);
        assertEquals(game, found.root);
        assertTrue(found.isInstalled());
        assertFalse(found.isReady());

        assertTrue(new File(game, "rotwk/lotrbfme2ep1.exe").delete());
        assertEquals("That one is always in the installer", GameFolder.Status.MISSING_ENGINE, GameFolder.inspect(game).status);
        assertTrue(new File(game, "rotwk/lotrbfme2ep1.exe").createNewFile());
        assertTrue(new File(game, "aotr").delete());
        assertEquals(GameFolder.Status.MISSING_MOD, GameFolder.inspect(game).status);
        assertFalse(GameFolder.inspect(game).isInstalled());
        assertTrue(new File(game, "aotr").mkdir());
        assertTrue(new File(game, "rotwk/game.dat").createNewFile());
        assertTrue(GameFolder.inspect(game).isReady());
        assertTrue(GameFolder.inspect(game).isInstalled());
    }

    @Test
    public void recognizesTheInstallerAndUnrelatedFolders() throws IOException {
        File downloads = temp.newFolder("Downloads");
        assertEquals(GameFolder.Status.NOT_FOUND, GameFolder.inspect(downloads).status);
        assertNull(GameFolder.inspect(downloads).installer);

        File program = new File(downloads, "AotR_Standalone_9.2.0_Installer.exe");
        assertTrue(program.createNewFile());
        for (File picked : new File[]{downloads, downloads.getParentFile()}) {
            GameFolder found = GameFolder.inspect(picked);
            assertEquals(GameFolder.Status.ONLY_INSTALLER, found.status);
            assertEquals(program, found.installer);
            assertNull(found.root);
            assertFalse(found.isReady());
        }
    }

    @Test
    public void anInstallationThatStoppedHalfwayIsNotReady() throws IOException {
        File data = new File(game, "unins000.dat");
        assertTrue(data.createNewFile());
        assertEquals(GameFolder.Status.UNFINISHED, GameFolder.inspect(game).status);
        assertTrue(new File(game, "bfme2").delete());
        assertEquals(GameFolder.Status.UNFINISHED, GameFolder.inspect(game).status);
        assertTrue(new File(game, "bfme2").mkdir());
        try (FileWriter out = new FileWriter(data)) {
            out.write("Inno Setup Uninstall Log");
        }
        assertTrue(GameFolder.inspect(game).isReady());
    }

    @Test
    public void handlesNothingAndAFile() throws IOException {
        assertEquals(GameFolder.Status.NOT_A_FOLDER, GameFolder.inspect(null).status);
        assertEquals(GameFolder.Status.NOT_A_FOLDER, GameFolder.inspect(temp.newFile("game.zip")).status);
        assertEquals(GameFolder.Status.NOT_A_FOLDER, GameFolder.inspect(new File(game, "gone")).status);
    }
}
