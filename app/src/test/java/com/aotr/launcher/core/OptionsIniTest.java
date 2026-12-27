package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OptionsIniTest {
    @Test
    public void writesWhatTheGameReads() {
        String text = OptionsIni.defaults(1280, 720).toString();
        assertTrue(text.contains("Resolution = 1280 720\r\n"));
        assertTrue(text.contains("HasSeenLogoMovies = yes\r\n"));
    }

    @Test
    public void keepsThePlayersSettingsWhenTheResolutionChanges() {
        OptionsIni options = OptionsIni.parse("ScrollFactor = 75\r\nResolution = 800 600\nNewSetting=1 2\r\n\r\n");
        options.setResolution(1920, 1080);
        assertEquals("ScrollFactor = 75\r\nResolution = 1920 1080\r\nNewSetting = 1 2\r\n", options.toString());
    }

    @Test
    public void readsBackItsOwnFile() {
        String text = OptionsIni.defaults(1280, 720).toString();
        assertEquals(text, OptionsIni.parse(text).toString());
        assertNull(OptionsIni.parse("").get("Resolution"));
    }
}
