package com.aotr.launcher.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class GameZipTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private File zip(String... names) throws IOException {
        return zip(StandardCharsets.UTF_8, names);
    }

    private File zip(Charset charset, String... names) throws IOException {
        File file = temp.newFile();
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(file), charset)) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name));
                if (!name.endsWith("/")) out.write(name.getBytes("UTF-8"));
                out.closeEntry();
            }
        }
        return file;
    }

    private static String[] game(String prefix) {
        return new String[]{
            prefix + "aotr/", prefix + "aotr/mod.big", prefix + "bfme2/art.big",
            prefix + "rotwk/game.dat", prefix + "rotwk/lotrbfme2ep1.exe"
        };
    }

    @Test
    public void unpacksAGameThatSitsInAFolder() throws IOException {
        String[] names = Arrays.copyOf(game("My Backup/AotR/"), 6);
        names[5] = "readme.txt";
        File target = temp.newFolder();
        try (ZipFile file = new ZipFile(zip(names))) {
            GameZip zip = GameZip.inspect(file);
            assertEquals(GameZip.Kind.GAME, zip.kind);
            long[] last = new long[2];
            zip.extract(file, target, (done, total) -> { last[0] = done; last[1] = total; return true; });
            assertEquals(zip.unpackedSize, last[0]);
            assertEquals(zip.unpackedSize, last[1]);
        }
        assertTrue(GameFolder.inspect(target).isReady());
        assertArrayEquals("My Backup/AotR/aotr/mod.big".getBytes("UTF-8"), Files.readAllBytes(new File(target, "aotr/mod.big").toPath()));
        assertFalse(new File(target, "readme.txt").exists());
    }

    @Test
    public void unpacksAGameAtTheTopAndWithBackslashes() throws IOException {
        for (String[] names : new String[][]{game(""), {"aotr\\mod.big", "bfme2\\art.big", "rotwk\\game.dat", "rotwk\\lotrbfme2ep1.exe"}}) {
            File target = temp.newFolder();
            try (ZipFile file = new ZipFile(zip(names))) {
                GameZip.inspect(file).extract(file, target, null);
            }
            assertTrue(GameFolder.inspect(target).isReady());
        }
    }

    @Test
    public void readsAccentedNamesInEitherEncoding() throws IOException {
        for (Charset charset : new Charset[]{StandardCharsets.UTF_8, Charset.forName("IBM437")}) {
            String[] names = Arrays.copyOf(game(""), 6);
            names[5] = "aotr/D\u00fanadan.wav";
            File target = temp.newFolder();
            try (ZipFile file = GameZip.open(zip(charset, names))) {
                GameZip.inspect(file).extract(file, target, null);
            }
            assertTrue(charset.name(), new File(target, "aotr/D\u00fanadan.wav").isFile());
        }
    }

    @Test(expected = IOException.class)
    public void refusesAFileThatIsNotAZip() throws IOException {
        File file = temp.newFile();
        Files.write(file.toPath(), new byte[]{'M', 'Z', 1, 2, 3, 4});
        GameZip.open(file).close();
    }

    @Test
    public void recognizesTheInstallerAndOtherZips() throws IOException {
        String name = "AotR/AotR_Standalone_9.2.0_Installer";
        File target = temp.newFolder("installer");
        try (ZipFile file = new ZipFile(zip("readme.txt", name + ".exe", name + "-1a.bin"))) {
            GameZip installer = GameZip.inspect(file);
            assertEquals(GameZip.Kind.INSTALLER, installer.kind);
            installer.extract(file, target, null);
        }
        assertEquals("Without the files around it", 2, target.list().length);
        assertEquals(GameFolder.Status.ONLY_INSTALLER, GameFolder.inspect(target).status);
        try (ZipFile file = new ZipFile(zip("photos/cat.jpg", "norotwk/game.dat"))) {
            assertEquals(GameZip.Kind.OTHER, GameZip.inspect(file).kind);
        }
    }

    @Test
    public void refusesToWriteOutsideTheFolder() throws IOException {
        String[] names = Arrays.copyOf(game(""), 6);
        names[5] = "../escaped.txt";
        File target = temp.newFolder("target");
        try (ZipFile file = new ZipFile(zip(names))) {
            GameZip.inspect(file).extract(file, target, null);
            fail("Expected the unsafe name to be refused");
        }
        catch (IOException e) {
            assertTrue(e.getMessage().contains("Unsafe path"));
        }
        assertFalse(new File(temp.getRoot(), "escaped.txt").exists());
    }

    @Test
    public void carriesOnAfterBeingStopped() throws IOException {
        File target = temp.newFolder();
        File source = zip(game(""));
        try (ZipFile file = new ZipFile(source)) {
            GameZip.inspect(file).extract(file, target, (done, total) -> done < total);
            fail("Expected the import to stop");
        }
        catch (InterruptedIOException expected) {}
        assertFalse(GameFolder.inspect(target).isReady());
        assertFalse("No half-written file is left", new File(target, "rotwk/lotrbfme2ep1.exe.part").exists());

        File kept = new File(target, "bfme2/art.big");
        assertTrue(kept.setLastModified(1000000000000L));
        try (ZipFile file = new ZipFile(source)) {
            GameZip.inspect(file).extract(file, target, null);
        }
        assertTrue(GameFolder.inspect(target).isReady());
        assertEquals("Files that were already complete are not written again", 1000000000000L, kept.lastModified());
    }

    @Test
    public void replacesAFileWithTheWrongSize() throws IOException {
        File target = temp.newFolder();
        assertTrue(new File(target, "aotr").mkdir());
        Files.write(new File(target, "aotr/mod.big").toPath(), new byte[]{1, 2, 3});
        try (ZipFile file = new ZipFile(zip(game("")))) {
            GameZip.inspect(file).extract(file, target, null);
        }
        assertArrayEquals("aotr/mod.big".getBytes("UTF-8"), Files.readAllBytes(new File(target, "aotr/mod.big").toPath()));
    }
}
