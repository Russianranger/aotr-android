package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HelperCommandTest {
    private static final String ORIGINAL = StartCommand.shortcut("Age of the Ring", StartCommand.PROGRAM)
        + "\n[Extra Data]\nexecArgs=" + StartCommand.ARGUMENTS + "\nscreenSize=1280x720\ncontrolsProfile=5\n";

    @Test
    public void startsTheGameThroughOurProgram() {
        assertEquals("[Desktop Entry]\n"
            + "Name=Measure Age of the Ring\n"
            + "Exec=wine C:\\\\\\\\aotr-helper\\\\\\\\helper.exe\n"
            + "Type=Application\n"
            + "StartupWMClass=lotrbfme2ep1.exe\n"
            + "\n[Extra Data]\n"
            + "execArgs=measure G:\\rotwk\\lotrbfme2ep1.exe -mod G:\\aotr\n"
            + "screenSize=1280x720\n"
            + "controlsProfile=5\n", HelperCommand.shortcut("Measure Age of the Ring", ORIGINAL, false, true));
    }

    @Test
    public void saysWhatOurProgramHasToDo() {
        String rest = " G:\\rotwk\\lotrbfme2ep1.exe -mod G:\\aotr\n";
        assertTrue(HelperCommand.shortcut("", ORIGINAL, true, false).contains("\nexecArgs=accelerate" + rest));
        assertTrue(HelperCommand.shortcut("", ORIGINAL, true, true).contains("\nexecArgs=accelerate,measure" + rest));
    }
}
