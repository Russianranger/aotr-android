package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class LogReportTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void putsPartsTogether() throws Exception {
        File file = write("a.log", "one\r\ntwo".getBytes(StandardCharsets.UTF_8));
        String text = new LogReport().section("First").line("Model", "Thor").line("ends\n").section("Second").file(file, 100).toString();
        assertEquals("=== First ===\nModel: Thor\nends\n\n=== Second ===\none\ntwo\n", text);
        text = new LogReport().file(new File(folder.getRoot(), "missing.log"), 100).toString();
        assertTrue(text, text.startsWith("(can't be read: "));
    }

    @Test
    public void shortensALongFile() throws Exception {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 1000; i++) content.append("Line ").append(i).append('\n');
        for (java.nio.charset.Charset charset : new java.nio.charset.Charset[]{StandardCharsets.UTF_8, StandardCharsets.UTF_16LE}) {
            File file = write("long.log", ("\uFEFF" + content).getBytes(charset));
            String text = new LogReport().file(file, 2001).toString();
            assertTrue(text, text.startsWith("Line 0\nLine 1\n"));
            assertTrue(text, text.contains(" bytes are left out here)\n"));
            assertTrue(text, text.endsWith("Line 998\nLine 999\n"));
            assertTrue(text.length() < 2100);
        }
    }

    @Test
    public void leavesOutWhatRepeats() {
        StringBuilder log = new StringBuilder("--------- beginning of main\n");
        for (int i = 10; i < 30; i++) log.append("12-28 19:35:").append(i).append(".476 W/System.err(115").append(i).append("): \tat com.winlator.Some.where()\n");
        log.append("12-28 19:35:08.476 I/libc    ( 99): Another line\n");
        assertEquals("--------- beginning of main\n12-28 19:35:10.476 W/System.err(11510): \tat com.winlator.Some.where()\n"
                     + "12-28 19:35:11.476 W/System.err(11511): \tat com.winlator.Some.where()\n12-28 19:35:12.476 W/System.err(11512): \tat com.winlator.Some.where()\n"
                     + "12-28 19:35:08.476 I/libc    ( 99): Another line\n(17 lines are left out, because the same came up 3 times before)\n",
                     LogReport.withoutRepeats(log.toString()));
    }

    @Test
    public void keepsShortAndEmptyLines() throws Exception {
        StringBuilder log = new StringBuilder("2026-12-30 03:35:25,310 - INFO - Completed.\n");
        for (int i = 0; i < 100; i++) log.append("qt: iCCP\n");
        for (int i = 0; i < 5; i++) log.append("\nLine ").append(i).append('\n');
        log.append("2026-12-30 03:35:28,859 - INFO - Completed.\nKeyError: 1");
        String text = new LogReport().file(write("update.log", log.toString().getBytes(StandardCharsets.UTF_8)), 10_000).toString();
        assertEquals("2026-12-30 03:35:25,310 - INFO - Completed.\nqt: iCCP\nqt: iCCP\nqt: iCCP\n\nLine 0\n\nLine 1\n\nLine 2\n\nLine 3\n\nLine 4\n"
                     + "2026-12-30 03:35:28,859 - INFO - Completed.\nKeyError: 1\n(97 lines are left out, because the same came up 3 times before)\n", text);
    }

    @Test
    public void findsWhatProgramsLeftBehind() throws Exception {
        long now = System.currentTimeMillis();
        write("Options.ini", new byte[1]);
        write("ReleaseCrashInfo.txt", new byte[1]).setLastModified(now - 5000);
        write("Launcher Files/logs/Launcher.LOG", new byte[1]).setLastModified(now - 1000);
        write("readme.txt", new byte[1]).setLastModified(now - 100_000_000);
        write("Maps/map.txt", new byte[1]);
        assertEquals("[Launcher.LOG, ReleaseCrashInfo.txt]", names(LogReport.findLogs(folder.getRoot(), 4, now - 1_000_000)));
        assertEquals("[ReleaseCrashInfo.txt]", names(LogReport.findLogs(folder.getRoot(), 0, now - 1_000_000)));
        assertEquals("[]", names(LogReport.findLogs(new File("/missing"), 4, 0)));
    }

    private static String names(List<File> files) {
        List<String> names = new ArrayList<>();
        for (File file : files) names.add(file.getName());
        return names.toString();
    }

    private File write(String name, byte[] data) throws Exception {
        File file = new File(folder.getRoot(), name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), data);
        return file;
    }
}
