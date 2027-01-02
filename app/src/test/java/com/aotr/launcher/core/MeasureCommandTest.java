package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MeasureCommandTest {
    @Test
    public void startsTheGameThroughOurProgram() {
        String original = StartCommand.shortcut("Age of the Ring", StartCommand.PROGRAM)
            + "\n[Extra Data]\nexecArgs=" + StartCommand.ARGUMENTS + "\nscreenSize=1280x720\ncontrolsProfile=5\n";
        assertEquals("[Desktop Entry]\n"
            + "Name=Measure Age of the Ring\n"
            + "Exec=wine C:\\\\\\\\aotr-measure\\\\\\\\measure.exe\n"
            + "Type=Application\n"
            + "StartupWMClass=lotrbfme2ep1.exe\n"
            + "\n[Extra Data]\n"
            + "execArgs=G:\\rotwk\\lotrbfme2ep1.exe -mod G:\\aotr\n"
            + "screenSize=1280x720\n"
            + "controlsProfile=5\n", MeasureCommand.shortcut("Measure Age of the Ring", original));
    }
}
