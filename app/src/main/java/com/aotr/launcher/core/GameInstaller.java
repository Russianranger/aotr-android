package com.aotr.launcher.core;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The mod team's Windows installer: a program made with Inno Setup, and the numbered files next to
 * it that hold the game. Their names look like AotR_Standalone_9.2.0_Installer.exe, and the same
 * with -1a.bin, -1b.bin, -2a.bin and so on at the end.
 */
public final class GameInstaller {
    private static final Pattern PART_END = Pattern.compile("-(\\d{1,3})([a-z]?)\\.bin", Pattern.CASE_INSENSITIVE);
    /** The game is far larger than this, so a smaller program can't hold all of it. */
    private static final long TOO_SMALL_FOR_THE_GAME = 1L << 30;

    public final File program;
    /** The program and its parts together, in bytes. */
    public final long size;
    /** Names of parts that are missing or cut short. Empty if everything seems to be there. */
    public final List<String> badParts = new ArrayList<>();

    public GameInstaller(File program) {
        this.program = program;
        String base = program.getName().substring(0, program.getName().lastIndexOf('.'));

        // Each part's number and letter. The letter is 0 if there is none, 1 for a, and so on
        Map<File, int[]> numbers = new TreeMap<>();
        int letters = 0;
        File[] files = program.getParentFile().listFiles();
        if (files != null) for (File file : files) {
            String name = file.getName();
            if (!name.regionMatches(true, 0, base, 0, base.length())) continue;
            Matcher end = PART_END.matcher(name.substring(base.length()));
            if (!end.matches()) continue;
            int letter = end.group(2).isEmpty() ? 0 : end.group(2).toLowerCase(Locale.ENGLISH).charAt(0) - 'a' + 1;
            letters = Math.max(letters, letter);
            numbers.put(file, new int[]{Integer.parseInt(end.group(1)), letter});
        }

        TreeMap<Integer, File> parts = new TreeMap<>();
        for (Map.Entry<File, int[]> entry : numbers.entrySet()) {
            int[] number = entry.getValue();
            parts.put((number[0] - 1) * Math.max(1, letters) + Math.max(0, number[1] - 1), entry.getKey());
        }

        long total = program.length();
        if (parts.isEmpty() && total < TOO_SMALL_FOR_THE_GAME) badParts.add(partName(base, 0, 1));
        for (int i = 0; !parts.isEmpty() && i <= parts.lastKey(); i++) {
            File part = parts.get(i);
            if (part == null || isCutShort(part)) badParts.add(partName(base, i, letters));
            if (part != null) total += part.length();
        }
        // Only the last part is smaller than the one before it, so if it isn't, another one should follow
        if (parts.size() > 2 && parts.lastEntry().getValue().length() == parts.lowerEntry(parts.lastKey()).getValue().length()) {
            badParts.add(partName(base, parts.lastKey() + 1, letters));
        }
        size = total;
    }

    /** Finds the installer among the files of one folder: its program, or else the ZIP it comes in. */
    static File find(File[] files) {
        File best = null;
        if (files != null) for (File file : files) {
            if (!GameFolder.isInstallerName(file.getName()) || !file.isFile()) continue;
            if (best == null || isZip(best) && !isZip(file)
                || isZip(best) == isZip(file) && file.lastModified() > best.lastModified()) best = file;
        }
        return best;
    }

    public static boolean isZip(File file) {
        return file.getName().toLowerCase(Locale.ENGLISH).endsWith(".zip");
    }

    private static String partName(String base, int index, int letters) {
        if (letters == 0) return base + "-" + (index + 1) + ".bin";
        return base + "-" + (index / letters + 1) + (char)('a' + index % letters) + ".bin";
    }

    /** Each part starts with its own full size, so a copy that stopped halfway can be recognized. */
    private static boolean isCutShort(File part) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(part))) {
            byte[] start = new byte[16];
            in.readFully(start);
            String id = new String(start, 0, 7, "US-ASCII");
            // Older versions of Inno Setup store the size in 4 bytes, newer ones in 8
            int bytes = id.equals("idska32") ? 4 : id.equals("idskb32") ? 8 : 0;
            long stated = 0;
            for (int i = bytes - 1; i >= 0; i--) stated = stated << 8 | start[8 + i] & 0xff;
            return bytes != 0 && stated != part.length();
        }
        catch (IOException e) {
            return true;
        }
    }
}
