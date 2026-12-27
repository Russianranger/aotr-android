package com.aotr.launcher.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Finds a copy of Age of the Ring in a folder the player picked, or says what is missing. */
public final class GameFolder {
    public enum Status {
        READY,
        /** Nothing was picked, or it can't be read. */
        NOT_A_FOLDER,
        /** The folder holds the Windows installer, which still has to be run. */
        ONLY_INSTALLER,
        /** Nothing here looks like the game. */
        NOT_FOUND,
        /** rotwk, or the program in it, is missing. */
        MISSING_ENGINE,
        /** aotr, the mod itself, is missing. */
        MISSING_MOD,
        /** bfme2, which holds most of the original art and sound, is missing. */
        MISSING_BASE_GAME
    }

    static final String ENGINE = "rotwk";
    static final String MOD = "aotr";
    static final String BASE_GAME = "bfme2";
    static final String PROGRAM = "game.dat";
    static final String STARTER = "lotrbfme2ep1.exe";

    public final Status status;
    /** The folder that holds aotr, bfme2 and rotwk, or null if none of them was found. */
    public final File root;

    private GameFolder(Status status, File root) {
        this.status = status;
        this.root = root;
    }

    public boolean isReady() {
        return status == Status.READY;
    }

    /**
     * Accepts the game's own folder, the folder around it, or one of the three folders inside it,
     * because all three are easy to pick by mistake.
     */
    public static GameFolder inspect(File picked) {
        if (picked == null || !picked.isDirectory()) return new GameFolder(Status.NOT_A_FOLDER, null);

        List<File> candidates = new ArrayList<>();
        candidates.add(picked);
        if (isGamePart(picked.getName()) && picked.getParentFile() != null) candidates.add(picked.getParentFile());
        File[] children = picked.listFiles();
        if (children != null) {
            for (File child : children) if (child.isDirectory()) candidates.add(child);
        }

        GameFolder best = null;
        int bestParts = 0;
        for (File candidate : candidates) {
            boolean engine = findFile(findFolder(candidate, ENGINE), PROGRAM) != null
                          && findFile(findFolder(candidate, ENGINE), STARTER) != null;
            boolean mod = findFolder(candidate, MOD) != null;
            boolean baseGame = findFolder(candidate, BASE_GAME) != null;

            int parts = (engine ? 1 : 0) + (mod ? 1 : 0) + (baseGame ? 1 : 0);
            if (parts <= bestParts) continue;

            Status status = !engine ? Status.MISSING_ENGINE
                          : !mod ? Status.MISSING_MOD
                          : !baseGame ? Status.MISSING_BASE_GAME
                          : Status.READY;
            best = new GameFolder(status, candidate);
            bestParts = parts;
            if (status == Status.READY) break;
        }
        if (best != null) return best;
        return new GameFolder(holdsInstaller(children) ? Status.ONLY_INSTALLER : Status.NOT_FOUND, null);
    }

    /** True for the names of the mod team's installer, on its own or still in its ZIP. */
    public static boolean isInstallerName(String name) {
        String lower = name.toLowerCase(Locale.ENGLISH);
        return lower.startsWith("aotr") && lower.contains("installer") && (lower.endsWith(".exe") || lower.endsWith(".zip"));
    }

    private static boolean holdsInstaller(File[] files) {
        if (files == null) return false;
        for (File file : files) if (file.isFile() && isInstallerName(file.getName())) return true;
        return false;
    }

    private static boolean isGamePart(String name) {
        return name.equalsIgnoreCase(ENGINE) || name.equalsIgnoreCase(MOD) || name.equalsIgnoreCase(BASE_GAME);
    }

    private static File findFolder(File parent, String name) {
        File found = find(parent, name);
        return found != null && found.isDirectory() ? found : null;
    }

    private static File findFile(File parent, String name) {
        File found = find(parent, name);
        return found != null && found.isFile() ? found : null;
    }

    /** Windows ignores upper and lower case in names, and Android storage may not. */
    private static File find(File parent, String name) {
        if (parent == null) return null;
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] files = parent.listFiles();
        if (files != null) {
            for (File file : files) if (file.getName().equalsIgnoreCase(name)) return file;
        }
        return null;
    }
}
