package com.aotr.launcher.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Locale;

/**
 * Makes Windows programs find files faster in Android's shared storage.
 *
 * Windows ignores upper and lower case in names. When a program asks for a file that isn't there, Wine
 * therefore reads the whole folder, to see if the file is there under another spelling. In a folder with
 * thousands of files that takes a tenth of a second, every time. Android's shared storage ignores upper and
 * lower case by itself, so there is nothing to find that way. Wine can't tell, except for folders that hold
 * a file with a certain name, which comes from another file system that does the same (CIOPFS). So we put
 * such a file in each of the game's folders.
 */
public final class CaseMarkers {
    static final String NAME = ".ciopfs";
    /** File names end like this. Asking Android about each one would take far too long. */
    private static final int LONGEST_ENDING = 5;

    private CaseMarkers() {}

    /** Marks a folder and all folders in it. Returns false if the storage tells upper and lower case apart. */
    public static boolean add(File root) {
        if (!canMark(root)) return false;
        Deque<File> folders = new ArrayDeque<>();
        folders.add(root);
        while (!folders.isEmpty()) {
            File folder = folders.remove();
            String[] names = folder.list();
            if (names == null) continue;
            boolean isMarked = false;
            for (String name : names) {
                if (name.equals(NAME)) isMarked = true;
                else if (mayBeFolder(name)) {
                    File inside = new File(folder, name);
                    if (inside.isDirectory()) folders.add(inside);
                }
            }
            if (!isMarked) mark(folder);
        }
        return true;
    }

    /** Creates these folders and marks them, for files that a Windows program is going to put there. */
    public static void create(File root, Collection<String> paths) {
        root.mkdirs();
        if (!canMark(root)) return;
        for (String path : paths) {
            for (int end = path.indexOf('/'); ; end = path.indexOf('/', end + 1)) {
                File folder = new File(root, end == -1 ? path : path.substring(0, end));
                if (folder.mkdir()) mark(folder);
                if (end == -1) break;
            }
        }
    }

    /** Marks the folder itself, and finds the marker again under another spelling. If that fails, it takes it away. */
    private static boolean canMark(File folder) {
        File marker = new File(folder, NAME);
        if (!marker.exists() && !mark(folder)) return false;
        if (new File(folder, NAME.toUpperCase(Locale.ENGLISH)).exists()) return true;
        marker.delete();
        return false;
    }

    private static boolean mark(File folder) {
        try {
            return new File(folder, NAME).createNewFile();
        }
        catch (IOException e) {
            // Without it the folder is only slower
            return false;
        }
    }

    private static boolean mayBeFolder(String name) {
        int dot = name.lastIndexOf('.');
        return dot == -1 || name.length() - dot > LONGEST_ENDING;
    }
}
