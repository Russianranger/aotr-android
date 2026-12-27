package com.aotr.launcher.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Looks through the device's storage for a complete copy of the game. */
public final class GameFinder {
    private static final int MAX_LEVELS = 4;
    /** Keeps the search short on devices with large collections of other games. */
    private static final int MAX_FOLDERS = 5000;

    private GameFinder() {}

    /** Searches the given places level by level, so the copy nearest the top wins. Null if there is none. */
    public static File find(List<File> places) {
        List<File> level = new ArrayList<>(places);
        int searched = 0;
        for (int depth = 0; depth <= MAX_LEVELS && !level.isEmpty(); depth++) {
            List<File> next = new ArrayList<>();
            for (File folder : level) {
                if (searched++ == MAX_FOLDERS) return null;
                File[] files = folder.listFiles();
                if (files == null) continue;
                if (GameFolder.check(folder, files).isReady()) return folder;
                for (File file : files) if (file.isDirectory() && isWorthSearching(file.getName())) next.add(file);
            }
            level = next;
        }
        return null;
    }

    /** Other apps' folders under Android/ can't be read, and hidden folders hold caches. */
    private static boolean isWorthSearching(String name) {
        return !name.startsWith(".") && !name.equals("Android");
    }
}
