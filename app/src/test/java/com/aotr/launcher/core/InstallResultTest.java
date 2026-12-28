package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class InstallResultTest {
    // Copied from logs of a made-up installer
    private static final String DAMAGED =
        "2026-12-27 17:50:31.551   Source file corrupted: SHA-1 hash mismatch.\r\n"
        + "2026-12-27 17:50:31.560   Message box (Abort/Retry/Ignore):\r\n"
        + "                          G:\\Age of the Ring\\bfme2\\art.big\r\n"
        + "                          \r\n"
        + "                          An error occurred while trying to copy a file:\r\n"
        + "                          The source file is corrupted.\r\n"
        + "2026-12-27 17:50:41.002   User chose Abort.\r\n";
    private static final String CLOSED =
        "2026-12-27 17:58:11.766   Message box (Yes/No):\r\n"
        + "                          Setup is not complete. If you exit now, the program will not be installed.\r\n"
        + "                          \r\n"
        + "                          Exit Setup?\r\n"
        + "2026-12-27 17:58:16.381   User chose Yes.\r\n";

    private static InstallResult read(String result, String log) {
        return InstallResult.read(result == null ? null : result.getBytes(StandardCharsets.UTF_8),
                                  log == null ? null : log.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void codeZeroIsSuccess() {
        assertTrue(read("code 0 \r\n", "").succeeded);
        assertTrue("A problem that was solved by trying again", read("code 0 \r\n", DAMAGED).succeeded);
        assertFalse(read("code 5 \r\n", "").succeeded);
        assertFalse(read("code 10 \r\n", "").succeeded);
        assertFalse(read("code  \r\n", "").succeeded);
    }

    @Test
    public void repeatsWhatTheInstallerSaid() {
        assertEquals("G:\\Age of the Ring\\bfme2\\art.big\nAn error occurred while trying to copy a file:\nThe source file is corrupted.",
                     read("code 5 \r\n", DAMAGED).problem);
    }

    @Test
    public void closingItIsNotAProblem() {
        assertNull(read("code 5 \r\n", CLOSED).problem);
        assertNull(read(null, null).problem);
        assertFalse(read(null, null).succeeded);
    }
}
