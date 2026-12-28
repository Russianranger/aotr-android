package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.ArrayList;
import java.util.List;

public class InstallPlanTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private InstallPlan plan(MadeUpInstaller installer) throws Exception {
        return new InstallPlan(new InnoSetup(installer.write(folder.newFolder())));
    }

    private static MadeUpInstaller installer() {
        return new MadeUpInstaller(false, InnoSetup.Compression.STORED, true);
    }

    /** All paths, with the size of what goes there. */
    private static String describe(InstallPlan plan) {
        List<String> paths = new ArrayList<>();
        for (InstallPlan.Chunk chunk : plan.chunks) for (InstallPlan.Item item : chunk.items) {
            for (String path : item.paths) paths.add(path + " " + item.location.size);
        }
        return paths.toString();
    }

    @Test
    public void takesWhatTheInstallerSuggests() throws Exception {
        InstallPlan plan = plan(installer()
            .add("{app}\\aotr\\mod.big", "1")
            .add("{app}\\music.big", "22").when("music and not extras", "", "", "")
            .add("{app}\\extras.big", "333").when("extras", "", "", "")
            .add("{app}\\rare.txt", "4444").when("", "rare", "", "")
            .add("{app}\\icon.txt", "55555").when("", "icon", "", "IsSomething")
            .add("{app}\\german.txt", "666666").when("", "", "german", "")
            .add("{app}\\english.txt", "7777777").when("main", "", "german english", ""));
        assertEquals("[aotr/mod.big 1, music.big 2, icon.txt 5, english.txt 7]", describe(plan));
        assertEquals(4, plan.files);
        assertEquals(15, plan.size);
        assertEquals("[aotr/Maps]", plan.folders.toString());
        assertEquals(4 * 4096, plan.sizeInBlocks(4096));
        assertEquals("[Files that aren't chosen by default: 3, such as {app}\\extras.big, {app}\\rare.txt, {app}\\german.txt, "
                     + "Files with a condition we can't check: 1, such as IsSomething, Programs it runs: 1, such as {app}\\redist\\setup.exe]",
                     plan.notes.toString());
    }

    @Test
    public void leavesOutWhatGoesElsewhere() throws Exception {
        InstallPlan plan = plan(installer()
            .add("{tmp}\\helper.dll", "1", MadeUpInstaller.NOT_COPIED)
            .add("{userappdata}\\Options.ini", "1")
            .add("{userappdata}\\Age of the Ring\\Options.ini", "1")
            .add("{code:getAOTRRoamingDir}\\Launcher Files\\settings.ini", "1")
            .add("{code:getAOTRRoamingDir}\\..\\other.ini", "1")
            .add("{app}\\{code:Folder}\\file.txt", "1")
            .add("{app}\\..\\file.txt", "1")
            .add("{app}\\with {{braces}.txt", "1"));
        // The game's settings wait inside its folder for the first start
        assertEquals("[.aotr-appdata/Options.ini 1, .aotr-appdata/Launcher Files/settings.ini 1, with {braces}.txt 1]", describe(plan));
        assertTrue(plan.notes.get(0), plan.notes.get(0).startsWith("Files for other places: 4, such as {userappdata}\\Options.ini"));
    }

    @Test
    public void laterFilesReplaceEarlierOnes() throws Exception {
        InstallPlan plan = plan(installer()
            .add("{app}\\Data\\one.ini", "1").add("{app}\\data\\ONE.ini", "22")
            .add("{app}\\two.ini", "1").add("{app}\\two.ini", "22", MadeUpInstaller.ONLY_IF_MISSING)
            .add("{app}\\three.ini", "22", MadeUpInstaller.ONLY_IF_THERE)
            .add("{app}\\four.ini", "1").add("{app}\\four.ini", "22", MadeUpInstaller.ONLY_IF_THERE)
            .add("{app}\\old.dll", "1").withVersion(2).add("{app}\\old.dll", "22").withVersion(1)
            .add("{app}\\new.dll", "1").withVersion(1).add("{app}\\new.dll", "22").withVersion(2)
            .add("{app}\\any.dll", "1").withVersion(2).add("{app}\\any.dll", "22", MadeUpInstaller.IGNORE_VERSION));
        assertEquals("[data/ONE.ini 2, two.ini 1, four.ini 2, old.dll 1, new.dll 2, any.dll 2]", describe(plan));
    }

    @Test
    public void readsTheRegistryValuesOfTheMod() throws Exception {
        int machine = InnoSetup.RegistryEntry.LOCAL_MACHINE;
        InstallPlan plan = plan(installer()
            .addRegistry(machine, "SOFTWARE\\AotR", "StandalonePath", InnoSetup.RegistryEntry.Type.TEXT, "{app}")
            .addRegistry(machine, "SOFTWARE\\AotR", "InstallPath", InnoSetup.RegistryEntry.Type.TEXT, "{app}\\aotr")
            .addRegistry(machine, "SOFTWARE\\AotR\\Standalone\\Game", "", InnoSetup.RegistryEntry.Type.TEXT, "a \"name\" {{x}")
            .addRegistry(machine, "SOFTWARE\\AotR\\Standalone\\Game", "Version", InnoSetup.RegistryEntry.Type.NUMBER, "$20009")
            .addRegistry(machine, "SOFTWARE\\AotR\\Standalone\\Game", "Other", InnoSetup.RegistryEntry.Type.NUMBER, "12")
            .addRegistry(machine, "SOFTWARE\\AotR\\Standalone\\Game", "Bytes", InnoSetup.RegistryEntry.Type.BINARY, "\0\u00ffz")
            .addRegistry(machine, "SOFTWARE\\AotR", "AppDataPath", InnoSetup.RegistryEntry.Type.TEXT, "{userappdata}\\Game")
            .addRegistry(machine, "SOFTWARE\\Other", "Name", InnoSetup.RegistryEntry.Type.TEXT, "x")
            .addRegistry(0x80000001, "SOFTWARE\\AotR", "Name", InnoSetup.RegistryEntry.Type.TEXT, "x"));
        assertEquals("[Software\\Wow6432Node\\AotR | StandalonePath = TEXT G:\\, Software\\Wow6432Node\\AotR | InstallPath = TEXT G:\\aotr, "
                     + "Software\\Wow6432Node\\AotR\\Standalone\\Game | null = TEXT a \"name\" {x}, "
                     + "Software\\Wow6432Node\\AotR\\Standalone\\Game | Version = NUMBER 00020009, "
                     + "Software\\Wow6432Node\\AotR\\Standalone\\Game | Other = NUMBER 0000000c, "
                     + "Software\\Wow6432Node\\AotR\\Standalone\\Game | Bytes = BINARY 00ff7a]", plan.registry.toString());
        // The names are enough to look into it. The data could be a serial number
        assertTrue(plan.notes.toString(), plan.notes.contains("Registry values we can't work out: 1, such as SOFTWARE\\AotR AppDataPath"));
        assertTrue(plan.notes.toString(), plan.notes.contains("Registry keys of others: 2, such as SOFTWARE\\Other, SOFTWARE\\AotR"));

        // What we write next to the game reads back the same
        byte[] export = GameRegistry.export(plan.registry).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(plan.registry.toString(), GameRegistry.fromExport(export, "C:\\data").toString());
    }

    @Test
    public void onlyUnderstandsTheGamesFolder() {
        assertEquals("aotr/data/x.ini", InstallPlan.inGame("{app}\\aotr\\\\data\\.\\x.ini"));
        assertEquals("", InstallPlan.inGame("{app}"));
        assertNull(InstallPlan.inGame("{app}x\\y"));
        assertNull(InstallPlan.inGame("C:\\x"));
        assertNull(InstallPlan.inGame("{app}\\a/../../b"));
    }
}
