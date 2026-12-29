package com.aotr.launcher.core;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateScriptTest {
    @Test
    public void keepsTheErrorsOfTheLauncher() {
        String script = UpdateScript.write();
        assertTrue(script, script.contains("shell.Run(\"cmd /c set QT_FORCE_STDERR_LOGGING=1& cd /d G:\\& G:\\AotR_Launcher.exe "
            + "2> C:\\aotr\\update.log\", 0, True)"));
        // Without the space, Windows would read the number as part of the arrow
        assertTrue(script, script.contains("code & \" > C:\\aotr\\result.txt\""));
        assertTrue(script, script.endsWith("\r\n"));
    }
}
