package com.aotr.launcher.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

public class EngineBuildTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static void write(File file, String text) throws IOException {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static String entry(String path, String text) throws Exception {
        StringBuilder checksum = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) checksum.append(String.format("%02x", b));
        return "\"" + path + "\": {\"checksum\": \"" + checksum + "\", \"file_size\": " + text.length() + "}";
    }

    /** The same layout as in the installer of version 10.1.0, whose list looks like this. */
    private File addEngine(File settings, String version, String more) throws Exception {
        File engine = new File(settings, "Launcher Files/engine/" + version);
        write(new File(engine, "gamedats/game.dat"), "program " + version);
        write(new File(engine, "gamedats/delayfix.dat"), "online " + version);
        write(new File(engine, "engine_manifest.json"), "{\"format\": 1, \"version\": \"" + version + "\", \"files\": {"
              + entry("gamedats/delayfix.dat", "online " + version) + ", " + entry("gamedats/game.dat", "program " + version) + more + "}, "
              + "\"game_dat\": \"gamedats/game.dat\", \"delayfix_dat\": \"gamedats/delayfix.dat\", \"ini\": null}");
        return engine;
    }

    private File createGame() throws IOException {
        File game = folder.newFolder();
        for (String path : new String[]{"aotr/mod.big", "bfme2/art.big", "rotwk/lotrbfme2ep1.exe", "AotR_Launcher.exe"}) write(new File(game, path), "x");
        return game;
    }

    @Test
    public void completesTheGame() throws Exception {
        File game = createGame();
        addEngine(new File(game, InstallPlan.APP_DATA), "1.1.0", "");
        assertEquals(GameFolder.Status.NEEDS_DOWNLOAD, GameFolder.inspect(game).status);

        EngineBuild engine = EngineBuild.find(new File(game, InstallPlan.APP_DATA));
        assertEquals("1.1.0", engine.version);
        engine.install(game);
        assertEquals("program 1.1.0", read(new File(game, "rotwk/game.dat")));
        assertArrayEquals(new String[]{"game.dat", "lotrbfme2ep1.exe"}, sorted(new File(game, "rotwk")));
        assertTrue(GameFolder.inspect(game).isReady());
    }

    private static String[] sorted(File folder) {
        String[] names = folder.list();
        java.util.Arrays.sort(names);
        return names;
    }

    @Test
    public void alsoCopiesFilesNextToTheProgram() throws Exception {
        File game = createGame(), settings = folder.newFolder();
        File engine = addEngine(settings, "1.0.2", ", " + entry("MSS/fix.asi", "code") + ", " + entry("MSS/fix.ini", "Fix = 1"));
        write(new File(engine, "MSS/fix.asi"), "code");
        write(new File(engine, "MSS/fix.ini"), "Fix = 1");
        EngineBuild.find(settings).install(game);
        assertEquals("code", read(new File(game, "rotwk/MSS/fix.asi")));
        assertEquals("Fix = 1", read(new File(game, "rotwk/MSS/fix.ini")));
        assertEquals("program 1.0.2", read(new File(game, "rotwk/game.dat")));
        assertFalse(new File(game, "rotwk/gamedats").exists());
    }

    @Test
    public void takesTheNewestCompleteOne() throws Exception {
        File settings = folder.newFolder();
        assertNull(EngineBuild.find(settings));
        addEngine(settings, "1.9.0", "");
        addEngine(settings, "1.10.0", "");
        assertEquals("1.10.0", EngineBuild.find(settings).version);
        // Cut short
        write(new File(addEngine(settings, "2.0.0", ""), "gamedats/game.dat"), "prog");
        // Other kinds
        write(new File(settings, "Launcher Files/engine/3.0.0/engine_manifest.json"), "{\"format\": 2, \"version\": \"3.0.0\"}");
        write(new File(settings, "Launcher Files/engine/4.0.0/engine_manifest.json"), "not a list");
        write(new File(settings, "Launcher Files/engine/5.0.0/other.txt"), "");
        assertEquals("1.10.0", EngineBuild.find(settings).version);
    }

    @Test
    public void refusesPathsOutsideOfTheGame() throws Exception {
        for (String path : new String[]{"../../aotr/mod.big", "/etc/passwd", "MSS/../../x", "C:x", "MSS\\\\x"}) {
            File settings = folder.newFolder();
            addEngine(settings, "1.1.0", ", " + entry(path, ""));
            assertNull(path, EngineBuild.find(settings));
        }
    }

    @Test
    public void leavesTheGameIncompleteIfTheEngineIsDamaged() throws Exception {
        File game = createGame(), settings = folder.newFolder();
        write(new File(addEngine(settings, "1.1.0", ""), "gamedats/game.dat"), "PROGRAM 1.1.0");
        EngineBuild engine = EngineBuild.find(settings);
        assertThrows(IOException.class, () -> engine.install(game));
        assertEquals(GameFolder.Status.NEEDS_DOWNLOAD, GameFolder.inspect(game).status);
    }
}
