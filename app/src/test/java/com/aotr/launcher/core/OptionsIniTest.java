package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class OptionsIniTest {
    @Test
    public void writesWhatTheGameReads() {
        String text = OptionsIni.defaults(null, 1280, 720).toString();
        assertTrue(text.contains("Resolution = 1280 720\r\n"));
        assertTrue(text.contains("HasSeenLogoMovies = yes\r\n"));
    }

    @Test
    public void startsFromTheInstallersFile() {
        byte[] file = "ScrollFactor = 75\r\nUnitDecals = yes\r\nModelLOD = UltraHigh\r\nResolution = 1920 1080\r\n".getBytes(StandardCharsets.US_ASCII);
        OptionsIni options = OptionsIni.defaults(file, 1280, 720);
        assertEquals("75", options.get("ScrollFactor"));
        assertEquals("yes", options.get("UnitDecals"));
        assertEquals("Medium", options.get("ModelLOD"));
        assertEquals("1280 720", options.get("Resolution"));
        assertEquals("yes", options.get("HasSeenLogoMovies"));
    }

    @Test
    public void keepsThePlayersSettingsWhenTheResolutionChanges() {
        OptionsIni options = OptionsIni.parse("ScrollFactor = 75\r\nResolution = 800 600\nNewSetting=1 2\r\n\r\n");
        options.setResolution(1920, 1080);
        assertEquals("ScrollFactor = 75\r\nResolution = 1920 1080\r\nNewSetting = 1 2\r\n", options.toString());
    }

    @Test
    public void describesOnlyWhatIsDrawn() {
        OptionsIni options = OptionsIni.parse("IPAddress = 192.168.1.2\r\nShadowLOD = Low\r\nMusicVolume = 60\r\nResolution = 1280 720\r\n");
        assertEquals("ShadowLOD Low, Resolution 1280 720", options.describeDetail());
        assertEquals("", OptionsIni.parse("").describeDetail());
    }

    @Test
    public void readsBackItsOwnFile() {
        String text = OptionsIni.defaults(null, 1280, 720).toString();
        assertEquals(text, OptionsIni.parse(text).toString());
        assertNull(OptionsIni.parse("").get("Resolution"));
    }
}
