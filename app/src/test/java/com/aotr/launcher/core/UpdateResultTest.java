package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class UpdateResultTest {
    private static final String CRASHED = "code -1073740791 \r\n";
    // Written by a test program that is made with the same tools as the mod's launcher
    private static final String PYTHON =
        "Traceback (most recent call last):\r\n"
        + "  File \"main.py\", line 15, in <lambda>\r\n"
        + "  File \"app\\data_manager.py\", line 6, in compare_versions\r\n"
        + "KeyError: 'bfme2_checksum'\r\n";

    private static UpdateResult read(String result, String log) {
        return UpdateResult.read(result == null ? null : result.getBytes(StandardCharsets.UTF_8),
                                 log == null ? null : log.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void onlyACrashIsAProblem() {
        assertTrue(read(CRASHED, null).crashed);
        assertTrue("How Windows itself writes that number", read("code 3221226505 \r\n", null).crashed);
        assertFalse(read("code 0 \r\n", PYTHON).crashed);
        assertFalse("The launcher ends itself, or something else ends it", read("code 1 \r\n", PYTHON).crashed);
        assertFalse("The player left through the side menu", read(null, PYTHON).crashed);
        assertFalse(read("code  \r\n", null).crashed);
    }

    @Test
    public void namesTheErrorAtTheEndOfAPythonReport() {
        assertEquals("KeyError: 'bfme2_checksum'", read(CRASHED, PYTHON).problem);
        assertEquals("KeyError: 'bfme2_checksum'\nqt: Later", read(CRASHED, "qt: Earlier\r\n" + PYTHON + "qt: Later\r\n").problem);
        assertEquals("Without its end", "int('x')", read(CRASHED, "Traceback (most recent call last):\n  File \"main.py\"\n    int('x')").problem);
    }

    @Test
    public void noticesALauncherThatIsTooOld() {
        // From the launcher of version 9.2.0 on an Ayn Thor, on 29 December 2026
        UpdateResult result = read(CRASHED, "2026-12-30 03:35:28,859 - INFO     - DataManager.compare_versions     - Called: {'game_version': '10.1.1'}\r\n"
            + "Traceback (most recent call last):\r\n"
            + "  File \"app\\utils.py\", line 23, in wrapper\r\n"
            + "  File \"app\\data_manager.py\", line 246, in compare_versions\r\n"
            + "TypeError: Version.__init__() takes 5 positional arguments but 7 were given\r\n");
        assertEquals("TypeError: Version.__init__() takes 5 positional arguments but 7 were given", result.problem);
        assertTrue(result.isTooOld);
        assertFalse(read(CRASHED, PYTHON).isTooOld);
        assertFalse(read(CRASHED, null).isTooOld);
        assertFalse(read("code 0 \r\n", null).isTooOld);
    }

    @Test
    public void takesTheLastOfSeveralReports() {
        String second = "\r\nDuring handling of the above exception, another exception occurred:\r\n\r\n"
            + "Traceback (most recent call last):\r\n  File \"main.py\", line 3, in <module>\r\n    int('x')\r\n    ~~~^^^^^\r\nValueError: two\r\nlines";
        assertEquals("ValueError: two\nlines", read(CRASHED, PYTHON + second).problem);
    }

    @Test
    public void otherwiseTakesTheLastLine() {
        assertEquals("This one was fatal", read(CRASHED, "A warning\r\nThis one was fatal\r\n\r\n").problem);
        assertNull(read(CRASHED, " \r\n").problem);
        assertNull(read(CRASHED, null).problem);
    }

    @Test
    public void staysShort() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 1000; i++) text.append("word ");
        assertEquals(301, read(CRASHED, text.toString()).problem.length());
    }
}
