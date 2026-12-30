package com.aotr.launcher.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** The text of a log export: titles, lines, and what other programs wrote into their own logs. */
public final class LogReport {
    /** What a player makes in the game. It says nothing about a problem, and can be a lot. */
    private static final List<String> NO_LOGS = Arrays.asList("maps", "replays", "save", "saves");

    private static final int MOST_REPEATS = 3;
    /** What differs between two lines that say the same: the time, and in Android's log also the number of the process. */
    private static final Pattern TIME_OR_PROCESS = Pattern.compile("^(?:\\d{4}-)?\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d[.,]\\d{3} |\\( *\\d+\\)(?=:)");

    private final StringBuilder text = new StringBuilder();

    public LogReport section(String title) {
        if (text.length() > 0) text.append('\n');
        text.append("=== ").append(title).append(" ===\n");
        return this;
    }

    public LogReport line(String line) {
        text.append(line);
        if (!line.endsWith("\n")) text.append('\n');
        return this;
    }

    public LogReport line(String name, Object value) {
        return line(name + ": " + value);
    }

    /** What is in a text file, without repeats. If that is more than so many bytes, only its beginning and, mostly, its end. */
    public LogReport file(File file, int most) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            byte[] start = read(in, 0, (int)Math.min(length, length > most ? most / 4 : most));
            boolean isWide = start.length > 1 && start[0] == (byte)0xff && start[1] == (byte)0xfe;
            Charset charset = isWide ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_8;
            append(new String(start, charset));
            if (length > most) {
                // Two bytes for each letter, so don't begin in the middle of one
                long position = length - most * 3L / 4 & ~1L;
                line("").line("(" + (position - start.length) + " bytes are left out here)");
                append(new String(read(in, position, (int)(length - position)), charset));
            }
        }
        catch (IOException e) {
            line("(can't be read: " + e.getMessage() + ")");
        }
        return this;
    }

    private void append(String content) {
        line(withoutRepeats(content.replace("\uFEFF", "").replace("\r", "")));
    }

    private static byte[] read(RandomAccessFile in, long position, int length) throws IOException {
        byte[] data = new byte[length];
        in.seek(position);
        in.readFully(data);
        return data;
    }

    /**
     * Shortens a log that says the same hundreds of times: the first few times are enough. Lines of Android's log
     * begin like this: 12-28 19:35:08.476 W/System.err(11575):
     */
    public static String withoutRepeats(String log) {
        Map<String, Integer> counts = new HashMap<>();
        StringBuilder result = new StringBuilder();
        int skipped = 0;
        for (String line : log.split("\r?\n")) {
            String message = TIME_OR_PROCESS.matcher(line).replaceAll("");
            if (!line.isEmpty() && counts.merge(message, 1, Integer::sum) > MOST_REPEATS) skipped++;
            else result.append(line).append('\n');
        }
        if (skipped > 0) result.append("(").append(skipped).append(" lines are left out, because the same came up ").append(MOST_REPEATS).append(" times before)\n");
        return result.toString();
    }

    /**
     * The logs that programs left in a folder, newest first: text files that changed after the given time.
     * A depth of 0 only looks at the folder's own files.
     */
    public static List<File> findLogs(File folder, int depth, long since) {
        List<File> found = new ArrayList<>();
        collect(folder, depth, since, found);
        found.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return found;
    }

    private static void collect(File folder, int depth, long since, List<File> found) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) {
            String name = file.getName().toLowerCase(Locale.ENGLISH);
            if (file.isDirectory()) {
                if (depth > 0 && !NO_LOGS.contains(name)) collect(file, depth - 1, since, found);
            }
            else if ((name.endsWith(".log") || name.endsWith(".txt")) && file.lastModified() >= since) found.add(file);
        }
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
