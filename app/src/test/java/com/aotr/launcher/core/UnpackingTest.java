package com.aotr.launcher.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

public class UnpackingTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final byte[] large = new byte[3_000_000], noise = new byte[20_000];

    private MadeUpInstaller installer(boolean old, InnoSetup.Compression compression, boolean solid) {
        new Random(1).nextBytes(noise);
        for (int i = 0; i < large.length; i++) large[i] = (byte)(i / 1000);
        MadeUpInstaller installer = new MadeUpInstaller(old, compression, solid)
            .add("{app}\\aotr\\large.big", large)
            .add("{app}\\left out.txt", "left out").when("extras", "", "", "")
            .add("{app}\\bfme2\\noise.big", noise)
            .add("{app}\\empty.txt", "")
            .addRegistry(InnoSetup.RegistryEntry.LOCAL_MACHINE, "SOFTWARE\\AotR", "StandalonePath", InnoSetup.RegistryEntry.Type.TEXT, "{app}");
        for (int i = 0; i < 300; i++) installer.add("{app}\\rotwk\\file " + i + ".ini", "number " + i);
        return installer;
    }

    private Unpacking prepare(File program) throws IOException {
        InnoSetup setup = new InnoSetup(program);
        return new Unpacking(setup, new InstallPlan(setup), new File(folder.getRoot(), "Age of the Ring"));
    }

    private void checkInstallation(MadeUpInstaller installer) throws Exception {
        Unpacking unpacking = prepare(installer.write(folder.newFolder()));
        // What an earlier attempt left behind
        new File(unpacking.target, "old").mkdirs();
        Files.write(new File(unpacking.target, "old/file.txt").toPath(), new byte[1]);

        unpacking.run(SetupUnpacker.LZMA_IN_JAVA, 4);
        assertEquals(unpacking.getProblem(), Unpacking.State.DONE, unpacking.getState());
        assertEquals(100, unpacking.getPercent());
        assertEquals(large.length + noise.length + 300 * 7 + 10 + 180 + 600, unpacking.getDone());
        assertArrayEquals(large, read(unpacking, "aotr/large.big"));
        assertArrayEquals(noise, read(unpacking, "bfme2/noise.big"));
        assertEquals(0, read(unpacking, "empty.txt").length);
        for (int i = 0; i < 300; i++) assertEquals("number " + i, new String(read(unpacking, "rotwk/file " + i + ".ini"), StandardCharsets.UTF_8));
        assertEquals(1735526400000L, new File(unpacking.target, "aotr/large.big").lastModified());
        assertTrue(new File(unpacking.target, "aotr/Maps").isDirectory());
        assertFalse(new File(unpacking.target, "left out.txt").exists());
        assertFalse(new File(unpacking.target, "old").exists());
        assertFalse(GameFolder.isUnfinished(unpacking.target.listFiles()));
        assertTrue(unpacking.describe(), unpacking.describe().contains("303 files, 0.00 GB"));
        assertTrue(new String(read(unpacking, "aotr.reg"), StandardCharsets.UTF_8).contains("\"StandalonePath\"=\"G:\\\\\""));
    }

    private static byte[] read(Unpacking unpacking, String path) throws IOException {
        return Files.readAllBytes(new File(unpacking.target, path).toPath());
    }

    @Test
    public void installsFromFilesPackedTogether() throws Exception {
        checkInstallation(installer(false, InnoSetup.Compression.LZMA2, true));
    }

    @Test
    public void installsFromFilesPackedOneByOne() throws Exception {
        checkInstallation(installer(false, InnoSetup.Compression.LZMA, false));
    }

    @Test
    public void installsFromAnOldInstaller() throws Exception {
        checkInstallation(installer(true, InnoSetup.Compression.ZLIB, true));
    }

    @Test
    public void installsFilesThatArentPacked() throws Exception {
        checkInstallation(installer(false, InnoSetup.Compression.STORED, false));
    }

    @Test
    public void reportsTheWholeAmountAtTheEnd() throws Exception {
        // With a large file at the end, writing takes longer than unpacking
        InnoSetup setup = new InnoSetup(installer(false, InnoSetup.Compression.LZMA2, true).add("{app}\\last.big", large).write(folder.newFolder()));
        InstallPlan plan = new InstallPlan(setup);
        long[] last = {0};
        SetupUnpacker.unpack(setup, plan, folder.newFolder(), SetupUnpacker.LZMA_IN_JAVA, 4, (done) -> {
            last[0] = done;
            // Everything else is done before the next look at it
            LockSupport.parkNanos(500_000_000);
            return true;
        });
        assertEquals(plan.size, last[0]);
    }

    @Test
    public void stops() throws Exception {
        Unpacking unpacking = prepare(installer(false, InnoSetup.Compression.LZMA2, true).write(folder.newFolder()));
        unpacking.run((packed, properties) -> {
            unpacking.stop();
            return SetupUnpacker.LZMA_IN_JAVA.open(packed, properties);
        }, 4);
        // It can be done before anyone notices, because the files are so small
        if (unpacking.getState() == Unpacking.State.DONE) return;
        assertEquals(Unpacking.State.STOPPED, unpacking.getState());
        assertTrue(GameFolder.isUnfinished(unpacking.target.listFiles()));
    }

    @Test
    public void saysWhenThereIsTooLittleSpace() throws Exception {
        InnoSetup setup = new InnoSetup(installer(false, InnoSetup.Compression.LZMA2, true).write(folder.newFolder()));
        File place = new File(folder.getRoot(), "full") {
            @Override
            public long getUsableSpace() {
                return 1000;
            }
        };
        File target = new File(place, "Age of the Ring") {
            @Override
            public File getParentFile() {
                return place;
            }
        };
        Unpacking unpacking = new Unpacking(setup, new InstallPlan(setup), target);
        unpacking.run(SetupUnpacker.LZMA_IN_JAVA, 4);
        assertEquals(Unpacking.State.NO_SPACE, unpacking.getState());
        assertFalse(target.exists());
    }

    @Test
    public void keepsTheSignWhileDeletingAnUnfinishedInstallation() throws Exception {
        Unpacking unpacking = prepare(installer(false, InnoSetup.Compression.LZMA2, true).write(folder.newFolder()));
        // An installation in Windows left these behind
        new File(unpacking.target, "aotr/data").mkdirs();
        Files.write(new File(unpacking.target, "aotr/data/file.txt").toPath(), new byte[1]);
        unpacking.stop();
        unpacking.run(SetupUnpacker.LZMA_IN_JAVA, 4);
        assertEquals(Unpacking.State.STOPPED, unpacking.getState());
        assertTrue(new File(unpacking.target, "aotr/data/file.txt").exists());
        assertTrue(GameFolder.isUnfinished(unpacking.target.listFiles()));
    }

    private Unpacking fail(File program) throws IOException {
        Unpacking unpacking = prepare(program);
        unpacking.run(SetupUnpacker.LZMA_IN_JAVA, 4);
        assertEquals(Unpacking.State.FAILED, unpacking.getState());
        assertTrue(GameFolder.isUnfinished(unpacking.target.listFiles()));
        return unpacking;
    }

    @Test
    public void saysWhichPartIsMissing() throws Exception {
        File program = installer(false, InnoSetup.Compression.LZMA2, true).write(folder.newFolder());
        assertTrue(new File(program.getParentFile(), "AotR_Installer-2a.bin").delete());
        assertEquals("AotR_Installer-2a.bin is missing", fail(program).getProblem());
    }

    @Test
    public void noticesDamagedFiles() throws Exception {
        File program = installer(false, InnoSetup.Compression.STORED, true).write(folder.newFolder());
        try (RandomAccessFile part = new RandomAccessFile(new File(program.getParentFile(), "AotR_Installer-1a.bin"), "rw")) {
            part.seek(1000);
            part.write(99);
        }
        assertEquals("The installer is damaged: aotr/large.big", fail(program).getProblem());
    }

    @Test
    public void survivesErrors() throws Exception {
        Unpacking unpacking = prepare(installer(false, InnoSetup.Compression.LZMA2, true).write(folder.newFolder()));
        unpacking.run((packed, properties) -> {
            throw new UnsatisfiedLinkError("no aotr");
        }, 4);
        assertEquals(Unpacking.State.FAILED, unpacking.getState());
        assertTrue(unpacking.describe(), unpacking.describe().contains("no aotr"));
    }

    @Test
    public void countsBlocksThatDontNeedEachOther() throws IOException {
        // Two blocks that aren't packed, and a packed one with new properties in between that goes on with the first
        byte[] data = {1, 0, 2, 9, 9, 9, (byte)0xc0, 0, 5, 0, 1, 7, (byte)0xe0, (byte)0xe0, 1, 0, 0, 1, 0};
        AtomicInteger blocks = new AtomicInteger();
        BlockCounter counter = new BlockCounter(new ByteArrayInputStream(data), blocks);
        while (counter.read() != -1);
        assertEquals(2, blocks.get());
    }

    private static byte[] limit(byte[] properties, long enough) {
        SetupUnpacker.limitDictionary(properties, enough);
        return properties;
    }

    @Test
    public void onlyAsksForTheMemoryThatIsNeeded() {
        assertEquals(32 << 20, SetupUnpacker.dictionarySize(new byte[]{26}));
        assertEquals(48 << 20, SetupUnpacker.dictionarySize(new byte[]{27}));
        assertArrayEquals(new byte[]{26}, limit(new byte[]{26}, 1L << 40));
        assertArrayEquals(new byte[]{8}, limit(new byte[]{26}, 1 << 16));
        assertArrayEquals(new byte[]{9}, limit(new byte[]{26}, (1 << 16) + 1));
        assertArrayEquals(new byte[]{8}, limit(new byte[]{26}, 0));
        assertArrayEquals(new byte[]{0x5d, 1, 0, 2, 0}, limit(new byte[]{0x5d, 0, 0, 0, 4}, (2 << 16) + 1));
        assertArrayEquals(new byte[]{0x5d, 0, 0, 0, 4}, limit(new byte[]{0x5d, 0, 0, 0, 4}, 1L << 40));
    }
}
