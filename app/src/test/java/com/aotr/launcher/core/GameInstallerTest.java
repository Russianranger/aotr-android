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
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class GameInstallerTest {
    private static final String BASE = "AotR_Standalone_9.2.0_Installer";
    private static final int FULL = 3000;

    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private File folder;
    private File program;

    /** The same names as version 9.2.0, with sizes that follow the same pattern. */
    @Before
    public void createInstaller() throws IOException {
        folder = temp.newFolder("LoTRBFME");
        program = new File(folder, BASE + ".exe");
        assertTrue(program.createNewFile());
        String[] ends = {"-1a", "-1b", "-2a", "-2b", "-3a", "-3b", "-4a", "-4b", "-5a", "-5b"};
        for (int i = 0; i < ends.length; i++) part(ends[i], i == 0 ? 2500 : i == ends.length - 1 ? 700 : FULL, "idska32");
    }

    private File part(String end, int size, String id) throws IOException {
        ByteBuffer start = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).put(id.getBytes("US-ASCII")).put((byte)0x1a);
        if (id.equals("idskb32")) start.putLong(size);
        else start.putInt(size).putInt(0x5d5d5d5d);
        File file = new File(folder, BASE + end + ".bin");
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.write(start.array());
            out.setLength(size);
        }
        return file;
    }

    private List<String> badParts() {
        return new GameInstaller(program).badParts;
    }

    @Test
    public void acceptsACompleteInstaller() {
        GameInstaller installer = new GameInstaller(program);
        assertEquals(Collections.emptyList(), installer.badParts);
        assertEquals(2500 + 8 * FULL + 700, installer.size);
    }

    @Test
    public void namesAPartThatIsMissing() {
        assertTrue(new File(folder, BASE + "-3b.bin").delete());
        assertTrue(new File(folder, BASE + "-1a.bin").delete());
        assertEquals(Arrays.asList(BASE + "-1a.bin", BASE + "-3b.bin"), badParts());
    }

    @Test
    public void noticesThatTheLastPartIsMissing() {
        assertTrue(new File(folder, BASE + "-5b.bin").delete());
        assertEquals(Collections.singletonList(BASE + "-5b.bin"), badParts());
        assertTrue(new File(folder, BASE + "-5a.bin").delete());
        assertEquals(Collections.singletonList(BASE + "-5a.bin"), badParts());
    }

    @Test
    public void namesAPartThatIsCutShort() throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(new File(folder, BASE + "-2a.bin"), "rw")) {
            file.setLength(1000);
        }
        try (RandomAccessFile file = new RandomAccessFile(new File(folder, BASE + "-4b.bin"), "rw")) {
            file.setLength(0);
        }
        assertEquals(Arrays.asList(BASE + "-2a.bin", BASE + "-4b.bin"), badParts());
    }

    @Test
    public void readsTheNewerPartFormatAndLeavesUnknownOnesAlone() throws IOException {
        part("-2a", FULL, "idskb32");
        part("-2b", FULL, "idskz99");
        assertEquals(Collections.emptyList(), badParts());
        try (RandomAccessFile file = new RandomAccessFile(new File(folder, BASE + "-2a.bin"), "rw")) {
            file.setLength(FULL - 1);
        }
        assertEquals(Collections.singletonList(BASE + "-2a.bin"), badParts());
    }

    @Test
    public void understandsPartsWithoutLetters() throws IOException {
        for (File file : folder.listFiles()) if (file.getName().endsWith(".bin")) assertTrue(file.delete());
        part("-1", 2500, "idska32");
        part("-2", FULL, "idska32");
        part("-4", 700, "idska32");
        assertEquals(Collections.singletonList(BASE + "-3.bin"), badParts());
    }

    @Test
    public void aProgramAloneIsNotEnough() {
        for (File file : folder.listFiles()) if (file.getName().endsWith(".bin")) assertTrue(file.delete());
        assertEquals(Collections.singletonList(BASE + "-1a.bin"), badParts());
    }

    @Test
    public void otherVersionsInTheSameFolderDoNotCount() throws IOException {
        File other = new File(folder, "AotR_Standalone_10.1.0_Installer.exe");
        assertTrue(other.createNewFile());
        assertTrue(new File(folder, "AotR_Standalone_10.1.0_Installer-1a.bin").createNewFile());
        assertEquals(Collections.emptyList(), badParts());
        assertTrue(program.setLastModified(1000000000L));
        assertEquals("The newest one", other, GameInstaller.find(folder.listFiles()));
    }

    @Test
    public void prefersTheProgramToTheZipItCameIn() throws IOException {
        File zip = new File(folder, BASE + ".zip");
        assertTrue(zip.createNewFile());
        assertTrue(program.setLastModified(1000000000L));
        assertEquals(program, GameInstaller.find(folder.listFiles()));
        assertTrue(program.delete());
        assertEquals(zip, GameInstaller.find(folder.listFiles()));
        assertTrue(zip.delete());
        assertNull(GameInstaller.find(folder.listFiles()));
        assertNull(GameInstaller.find(null));
    }
}
