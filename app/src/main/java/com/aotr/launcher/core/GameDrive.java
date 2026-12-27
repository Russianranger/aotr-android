package com.aotr.launcher.core;

import java.io.File;

/**
 * The game always appears to Windows as drive G, wherever its folder really is. That keeps spaces
 * and special characters in the real path out of the start command and the registry.
 */
public final class GameDrive {
    public static final String LETTER = "G";

    private GameDrive() {}

    /** Builds a Windows path on the game's drive: path("rotwk", "game.dat") is G:\rotwk\game.dat. */
    public static String path(String... parts) {
        return LETTER + ":\\" + String.join("\\", parts);
    }

    /**
     * Points the game's drive at a folder in Winlator's list of drives, and keeps the others.
     * The list has no separators: "D:/storage/emulated/0/DownloadE:/data/data/...".
     */
    public static String withGame(String drives, File root) {
        StringBuilder result = new StringBuilder();
        int colon = drives.indexOf(':');
        while (colon > 0) {
            int next = drives.indexOf(':', colon + 1);
            String letter = drives.substring(colon - 1, colon);
            String path = drives.substring(colon + 1, next == -1 ? drives.length() : next - 1);
            if (!letter.equalsIgnoreCase(LETTER)) result.append(letter).append(':').append(path);
            colon = next;
        }
        return result.append(LETTER).append(':').append(root.getAbsolutePath()).toString();
    }

    /** Winlator splits its list of drives at colons, so a folder with one in its path can't be used. */
    public static boolean canHold(File root) {
        return root.getAbsolutePath().indexOf(':') == -1;
    }
}
