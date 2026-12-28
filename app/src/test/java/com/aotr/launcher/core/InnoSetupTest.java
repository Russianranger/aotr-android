package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public class InnoSetupTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static MadeUpInstaller installer(boolean old) {
        return new MadeUpInstaller(old, InnoSetup.Compression.LZMA2, true)
            .add("{app}\\aotr\\mod.big", "mod").when("main", "icon", "english", "IsWin64")
            .add("{app}\\one.dll", "one", MadeUpInstaller.IGNORE_VERSION).withVersion(0x0001000200030004L)
            .add("{tmp}\\two.dll", "two", MadeUpInstaller.NOT_COPIED)
            .addRegistry(InnoSetup.RegistryEntry.LOCAL_MACHINE, "SOFTWARE\\AotR", "Number", InnoSetup.RegistryEntry.Type.NUMBER, "$20009");
    }

    private void check(InnoSetup setup) {
        assertEquals("Made up", setup.appName);
        assertEquals("1.0", setup.appVersion);
        assertEquals(InnoSetup.Compression.LZMA2, setup.compression);
        assertEquals(2, setup.slicesPerDisk);
        assertEquals("[german, english]", setup.languages.toString());
        assertEquals("[full, small]", setup.types.toString());
        assertEquals(3, setup.components.size());
        assertTrue(setup.components.get(0).isFixed);
        assertEquals("full", setup.components.get(1).types);
        assertFalse(setup.tasks.get(0).isUnchecked);
        assertTrue(setup.tasks.get(1).isUnchecked);
        assertEquals("[{app}\\aotr\\Maps]", setup.folders.toString());

        assertEquals(3, setup.files.size());
        InnoSetup.FileEntry file = setup.files.get(0);
        assertEquals("{app}\\aotr\\mod.big", file.target);
        assertEquals("main icon english IsWin64", file.conditions.components + " " + file.conditions.tasks + " " + file.conditions.languages + " " + file.conditions.check);
        assertFalse(file.ignoresVersion || file.isTemporary || file.isUninstaller);
        assertTrue(setup.files.get(1).ignoresVersion);
        assertTrue(setup.files.get(2).isTemporary);
        assertEquals(1, setup.files.get(1).location);

        InnoSetup.Location location = setup.locations.get(1);
        assertEquals(3, location.offset);
        assertEquals(3, location.size);
        assertEquals(0x0001000200030004L, location.fileVersion);
        assertEquals(-1, setup.locations.get(0).fileVersion);
        assertTrue(location.isCompressed && location.timeIsUtc && !location.isEncrypted && !location.callsAreAbsolute);
        assertEquals(1735526400000L, location.timeInMillis());

        assertEquals("$20009", setup.registry.get(0).data);
        assertEquals(InnoSetup.RegistryEntry.Type.NUMBER, setup.registry.get(0).type);
        assertEquals("{app}\\redist\\setup.exe", setup.programs.get(0).program);
        assertEquals("/quiet", setup.programs.get(0).arguments);
    }

    @Test
    public void readsTheListsOfANewVersion() throws Exception {
        InnoSetup setup = new InnoSetup(installer(false).write(folder.getRoot()));
        assertEquals("6.6.1", setup.version);
        check(setup);
    }

    @Test
    public void readsTheListsOfAnOldVersion() throws Exception {
        InnoSetup setup = new InnoSetup(installer(true).write(folder.getRoot()));
        assertEquals("6.1.0", setup.version);
        check(setup);
    }

    @Test
    public void turnsDownOtherPrograms() throws Exception {
        File file = folder.newFile("setup.exe");
        Files.write(file.toPath(), new byte[100000]);
        assertThrows(InnoSetup.UnknownFormat.class, () -> new InnoSetup(file));
    }

    @Test
    public void turnsDownFormatsThatDontAddUp() throws Exception {
        MadeUpInstaller changed = installer(false);
        changed.extraBytes = 7;
        File file = changed.write(folder.getRoot());
        assertThrows(InnoSetup.UnknownFormat.class, () -> new InnoSetup(file));
    }

    @Test
    public void turnsDownVersionsThatAreTooOld() throws Exception {
        MadeUpInstaller changed = installer(true);
        changed.id = "Inno Setup Setup Data (5.5.7) (u)";
        File file = changed.write(folder.getRoot());
        assertThrows(InnoSetup.UnknownFormat.class, () -> new InnoSetup(file));
    }

    @Test
    public void noticesDamage() throws Exception {
        File file = installer(false).write(folder.getRoot());
        byte[] data = Files.readAllBytes(file.toPath());
        data[data.length - 10] ^= 1;
        Files.write(file.toPath(), data);
        assertEquals("The installer is damaged", assertThrows(IOException.class, () -> new InnoSetup(file)).getMessage());
    }
}
