package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InstallScriptTest {
    @Test
    public void runsTheInstallerForAFolderOnTheGameDrive() {
        String script = InstallScript.write("AotR_Standalone_9.2.0_Installer.exe", "Age of the Ring");
        assertTrue(script, script.contains("shell.Run(\"\"\"I:\\AotR_Standalone_9.2.0_Installer.exe\"\" /SP- /SILENT /NORESTART "
            + "\"\"/DIR=G:\\Age of the Ring\"\" \"\"/LOG=C:\\aotr\\install.log\"\"\", 1, True)"));
        assertTrue(script, script.contains("\"regedit /E C:\\aotr\\aotr.reg \"\"HKEY_LOCAL_MACHINE\\Software\\Wow6432Node\\AotR\"\"\""));
        // Without the space, Windows would read the number as part of the arrow
        assertTrue(script, script.contains("code & \" > C:\\aotr\\result.txt\""));
    }

    @Test
    public void quotesNamesWithOtherLetters() {
        assertEquals("\"a b\"", InstallScript.quote("a b"));
        assertEquals("\"\"\"x\"\"\"", InstallScript.quote("\"x\""));
        assertEquals("\"caf\" & ChrW(233) & \".exe\"", InstallScript.quote("caf\u00e9.exe"));
    }
}
