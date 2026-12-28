package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

public class GameRegistryTest {
    private static final String APP_DATA = "C:\\users\\xuser\\AppData\\Roaming\\Age of the Ring";
    private static final String KEY = "Software\\Wow6432Node\\AotR";

    // Made up for this test: not copied from a real install, and with no CD key
    private static final String EXPORT =
        "Windows Registry Editor Version 5.00\r\n\r\n"
        + "[HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\AotR]\r\n"
        + "\"InstallPath\"=\"D:\\\\Games\\\\AotR\\\\aotr\"\r\n"
        + "\"StandalonePath\"=\"D:\\\\Games\\\\AotR\"\r\n"
        + "\"AppDataPath\"=\"C:\\\\Users\\\\Sam\\\\AppData\\\\Roaming\\\\Age of the Ring\"\r\n"
        + "\"Version\"=\"10.0\"\r\n"
        + "\"Elsewhere\"=\"D:\\\\Games\\\\AotR2\\\\x\"\r\n\r\n"
        + "[HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\AotR\\Standalone\\The Lord of the Rings, The Rise of the Witch-king]\r\n"
        + "@=\"say \\\"hi\\\"\"\r\n"
        + "\"InstallPath\"=\"d:\\\\games\\\\aotr\\\\rotwk\\\\\"\r\n"
        + "\"Version\"=dword:00020001\r\n"
        + "\"Blob\"=hex:01,02,\\\r\n  0a,ff\r\n"
        + "\"Odd\"=hex(7):00,00\r\n\r\n"
        + "[HKEY_LOCAL_MACHINE\\SOFTWARE\\WOW6432Node\\AotRExtra]\r\n"
        + "\"InstallPath\"=\"C:\\\\bad\"\r\n\r\n"
        + "[HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n"
        + "\"Bad\"=\"C:\\\\bad.exe\"\r\n\r\n"
        + "[HKEY_CURRENT_USER\\Software\\WOW6432Node\\AotR]\r\n"
        + "\"Bad\"=\"1\"\r\n";

    private static RegistryValue find(List<RegistryValue> values, String key, String name) {
        for (RegistryValue value : values) {
            if (value.key.equals(key) && (name == null ? value.name == null : name.equals(value.name))) return value;
        }
        return null;
    }

    private static void checkExport(byte[] file) {
        List<RegistryValue> values = GameRegistry.fromExport(file, APP_DATA);
        String engine = KEY + "\\Standalone\\The Lord of the Rings, The Rise of the Witch-king";

        assertEquals("G:\\aotr", find(values, KEY, "InstallPath").data);
        assertEquals("G:\\", find(values, KEY, "StandalonePath").data);
        assertEquals(APP_DATA, find(values, KEY, "AppDataPath").data);
        assertEquals("10.0", find(values, KEY, "Version").data);
        assertEquals("D:\\Games\\AotR2\\x", find(values, KEY, "Elsewhere").data);
        assertEquals("G:\\rotwk\\", find(values, engine, "InstallPath").data);
        assertEquals("say \"hi\"", find(values, engine, null).data);
        assertEquals(0x00020001, find(values, engine, "Version").asNumber());
        assertEquals("01020aff", find(values, engine, "Blob").data);
        assertEquals("Only the mod's own keys, without the value type we can't write", 9, values.size());
    }

    @Test
    public void readsAnExportFromWindows() {
        byte[] body = EXPORT.getBytes(StandardCharsets.UTF_16LE);
        byte[] file = new byte[body.length + 2];
        file[0] = (byte)0xff;
        file[1] = (byte)0xfe;
        System.arraycopy(body, 0, file, 2, body.length);
        checkExport(file);
    }

    @Test
    public void readsAnExportFromWine() {
        checkExport(EXPORT.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void ignoresAFileThatIsNotAnExport() {
        assertTrue(GameRegistry.fromExport("hello".getBytes(StandardCharsets.UTF_8), APP_DATA).isEmpty());
        assertTrue(GameRegistry.fromExport(new byte[0], APP_DATA).isEmpty());
    }

    @Test
    public void anExportCorrectsTheDefaults() {
        List<RegistryValue> values = GameRegistry.forGame(EXPORT.getBytes(StandardCharsets.UTF_8), APP_DATA);
        assertEquals("From the export", "10.0", find(values, KEY, "Version").data);
        assertEquals("G:\\rotwk\\", find(values, GameRegistry.WITCH_KING, "InstallPath").data);
        assertEquals("From the defaults", "Age of the Ring", find(values, GameRegistry.WITCH_KING, "UserDataLeafName").data);
        assertEquals("G:\\bfme2", find(values, GameRegistry.BATTLE_2, "InstallPath").data);

        int paths = 0;
        for (RegistryValue value : values) if (value.key.equalsIgnoreCase(GameRegistry.WITCH_KING) && "InstallPath".equals(value.name)) paths++;
        assertEquals("One value for each name", 1, paths);
    }

    @Test
    public void theOriginalGamesKeysGetTheSameValues() {
        List<RegistryValue> values = GameRegistry.forGame(EXPORT.getBytes(StandardCharsets.UTF_8), APP_DATA);
        String original = GameRegistry.ORIGINALS + "The Lord of the Rings, The Rise of the Witch-king";
        assertEquals("G:\\rotwk\\", find(values, original, "InstallPath").data);
        assertEquals("Age of the Ring", find(values, original, "UserDataLeafName").data);
        assertEquals("01020aff", find(values, original, "Blob").data);
        assertEquals("G:\\bfme2\\", find(GameRegistry.forGame(null, APP_DATA), GameRegistry.ORIGINALS + "The Battle for Middle-earth II", "InstallPath").data);
    }

    @Test
    public void defaultsPointAtOurDrive() {
        List<RegistryValue> values = GameRegistry.defaults(APP_DATA);
        assertEquals("G:\\aotr", find(values, GameRegistry.AOTR, "InstallPath").data);
        assertEquals("Age of the Ring", find(values, GameRegistry.WITCH_KING, "UserDataLeafName").data);
        assertEquals("G:\\bfme2\\lotrbfme2.exe", find(values, GameRegistry.BATTLE_2 + "\\lotrbfme2.exe", null).data);
        assertNotNull(find(values, GameRegistry.BATTLE_2, "InstallPath"));
        for (RegistryValue value : values) assertTrue(value.key, value.key.startsWith(KEY));
    }

    @Test
    public void makesUpSerialsLikeTheInstaller() {
        String serial = GameRegistry.makeUpSerial(new Random(1));
        assertTrue(serial, serial.matches("[A-Z0-9]{20}"));
        assertEquals("Software\\Wow6432Node\\AotR\\Standalone\\The Lord of the Rings, The Rise of the Witch-king\\ergc", GameRegistry.SERIAL_KEYS[0][0]);
        assertEquals("Software\\Wow6432Node\\Electronic Arts\\Electronic Arts\\The Battle for Middle-earth II\\ergc", GameRegistry.SERIAL_KEYS[1][1]);
    }

    @Test
    public void readsTheVersionFromWinesFile() throws Exception {
        java.io.File file = java.io.File.createTempFile("system", ".reg");
        String text = "WINE REGISTRY Version 2\n\n[Software\\\\Other] 1\n\"Version\"=\"1\"\n\n"
                      + "[Software\\\\Wow6432Node\\\\AotR] 1735380000\n#time=1db5900\n\"InstallPath\"=\"G:\\\\aotr\"\n\"Version\"=\"10.1.1\"\n\n"
                      + "[Software\\\\Wow6432Node\\\\AotR\\\\Standalone] 1\n\"Version\"=\"3\"\n";
        java.nio.file.Files.write(file.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("10.1.1", GameRegistry.readVersion(file));
        java.nio.file.Files.write(file.toPath(), text.replace("AotR]", "Else]").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNull(GameRegistry.readVersion(file));
        file.delete();
    }
}
