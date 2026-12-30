package com.aotr.launcher.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Finds out whether storage ignores upper and lower case in names, like Windows does. Android's shared storage and
 * SD cards normally do. {@link WinePatch} tells Wine, which then finds files much faster.
 */
public final class LetterCase {
    private static final String TEST = ".aotr-case";
    /** Test builds up to 68 put an empty file with this name in each of the game's folders, to tell Wine. */
    static final String MARKER = ".ciopfs";
    /** File names end like this. Asking Android about each one would take far too long. */
    private static final int LONGEST_ENDING = 5;

    private LetterCase() {}

    /** Creates a file in this folder for a moment. If that isn't possible, the answer is no: that is only slower. */
    public static boolean isIgnored(File folder) {
        File test = new File(folder, TEST);
        try {
            if (!test.createNewFile() && !test.isFile()) return false;
            return new File(folder, TEST.toUpperCase(Locale.ENGLISH)).exists();
        }
        catch (IOException e) {
            return false;
        }
        finally {
            test.delete();
        }
    }

    /** Takes the files from older test builds away again. The mod's launcher would call them unknown, and offer to delete them. */
    public static void removeMarkers(File root) {
        // The first one to come is the last one to go, so that this starts again if something interrupts it
        if (!new File(root, MARKER).isFile()) return;
        List<File> markers = new ArrayList<>();
        Deque<File> folders = new ArrayDeque<>();
        folders.add(root);
        while (!folders.isEmpty()) {
            File folder = folders.remove();
            String[] names = folder.list();
            if (names != null) for (String name : names) {
                if (name.equals(MARKER)) markers.add(new File(folder, name));
                else if (mayBeFolder(name)) {
                    File inside = new File(folder, name);
                    if (inside.isDirectory()) folders.add(inside);
                }
            }
        }
        for (int i = markers.size() - 1; i >= 0; i--) markers.get(i).delete();
    }

    private static boolean mayBeFolder(String name) {
        int dot = name.lastIndexOf('.');
        return dot == -1 || name.length() - dot > LONGEST_ENDING;
    }
}
