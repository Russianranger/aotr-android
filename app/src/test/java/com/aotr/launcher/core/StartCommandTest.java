package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.winlator.core.StringUtils;

import org.junit.Test;

public class StartCommandTest {
    /** Reads the path back the way Winlator's Shortcut class does. */
    private static String readBack(String shortcut) {
        for (String line : shortcut.split("\n")) {
            if (line.startsWith("Exec=")) {
                String exec = line.substring("Exec=".length());
                return StringUtils.unescapeDOSPath(exec.substring(exec.lastIndexOf("wine ") + 4));
            }
        }
        return null;
    }

    @Test
    public void winlatorReadsBackTheSamePath() {
        for (String program : new String[]{StartCommand.PROGRAM, StartCommand.UPDATER, InstallScript.PROGRAM}) {
            assertEquals(program, readBack(StartCommand.shortcut("Age of the Ring", program)).trim());
        }
    }

    @Test
    public void spacesSurviveToo() {
        String line = "Exec=wine " + StartCommand.escape("G:\\my games\\a b.exe");
        assertEquals("G:\\my games\\a b.exe", readBack(line).trim());
    }

    @Test
    public void startsTheModFromItsFolder() {
        assertEquals("-mod G:\\aotr", StartCommand.ARGUMENTS);
        String shortcut = StartCommand.shortcut("Age of the Ring", StartCommand.PROGRAM);
        assertTrue(shortcut, shortcut.startsWith("[Desktop Entry]\n"));
        assertTrue(shortcut, shortcut.endsWith("StartupWMClass=lotrbfme2ep1.exe\n"));
    }
}
