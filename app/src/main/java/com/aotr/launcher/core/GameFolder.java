package com.aotr.launcher.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Finds a copy of Age of the Ring in a folder the player picked, or says what is missing. */
public final class GameFolder {
    public enum Status {
        READY,
        /**
         * Only game.dat is missing, the engine. The mod's own launcher is here, and downloads it. Normally
         * {@link #complete} puts it in place before anyone sees this.
         */
        NEEDS_DOWNLOAD,
        /** Nothing was picked, or it can't be read. */
        NOT_A_FOLDER,
        /** The folder holds the mod team's Windows installer, which still has to be run. */
        ONLY_INSTALLER,
        /** The installer was stopped before it was done, so files are missing. */
        UNFINISHED,
        /** Nothing here looks like the game. */
        NOT_FOUND,
        /** rotwk, or a program in it, is missing. */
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
    static final String UPDATER = "AotR_Launcher.exe";
    /** The installer creates this file first and fills it in last. */
    private static final String UNINSTALL_DATA = "unins000.dat";
    /** Our own sign for the same, because the installer sometimes takes its file away again when it gets interrupted. */
    private static final String UNFINISHED = ".aotr-unfinished";

    public final Status status;
    /** The folder that holds aotr, bfme2 and rotwk, or null if none of them was found. */
    public final File root;
    /** The installer's program, or the ZIP it comes in. Null unless the status is ONLY_INSTALLER. */
    public final File installer;
    /** True if the mod team's own launcher is here too. The game runs without it, but it is what updates the game. */
    public final boolean hasUpdater;
    private final int parts;

    private GameFolder(Status status, File root, int parts, boolean hasUpdater, File installer) {
        this.status = status;
        this.root = root;
        this.parts = parts;
        this.hasUpdater = hasUpdater;
        this.installer = installer;
    }

    public boolean isReady() {
        return status == Status.READY;
    }

    /** True if the installer has done its work here, even if the game can't start yet. */
    public boolean isInstalled() {
        return isReady() || status == Status.NEEDS_DOWNLOAD;
    }

    /**
     * Accepts the game's own folder, the folder around it, or one of the three folders inside it,
     * because all three are easy to pick by mistake.
     */
    public static GameFolder inspect(File picked) {
        File[] files = picked == null ? null : picked.listFiles();
        if (files == null) return new GameFolder(Status.NOT_A_FOLDER, null, 0, false, null);

        List<File> candidates = new ArrayList<>();
        candidates.add(picked);
        if (isGamePart(picked.getName()) && picked.getParentFile() != null) candidates.add(picked.getParentFile());
        for (File file : files) if (file.isDirectory()) candidates.add(file);

        GameFolder best = null;
        for (File candidate : candidates) {
            GameFolder found = check(candidate, candidate.listFiles());
            if (found.isReady()) return found;
            if (found.parts > (best == null ? 0 : best.parts)) best = found;
        }
        if (best != null) return best;

        for (File candidate : candidates) {
            File installer = GameInstaller.find(candidate.listFiles());
            if (installer != null) return new GameFolder(Status.ONLY_INSTALLER, null, 0, false, installer);
        }
        return new GameFolder(Status.NOT_FOUND, null, 0, false, null);
    }

    /**
     * The same, but puts the engine in place first if that is all that is missing. Since version 10.1, the mod's
     * installer leaves this to the mod's own launcher, see {@link EngineBuild}.
     */
    public static synchronized GameFolder complete(File picked) {
        GameFolder found = inspect(picked);
        EngineBuild engine = found.status == Status.NEEDS_DOWNLOAD ? EngineBuild.find(new File(found.root, InstallPlan.APP_DATA)) : null;
        if (engine == null) return found;
        try {
            engine.install(found.root);
        }
        catch (IOException e) {
            // The mod's launcher can still download it
            return found;
        }
        return inspect(found.root);
    }

    /** Checks one folder, given the files in it, without looking further. */
    static GameFolder check(File folder, File[] files) {
        File engineFolder = find(files, ENGINE, true);
        File[] engineFiles = engineFolder == null ? null : engineFolder.listFiles();
        boolean updater = find(files, UPDATER, false) != null;
        boolean program = find(engineFiles, PROGRAM, false) != null;
        boolean engine = find(engineFiles, STARTER, false) != null && (program || updater);
        boolean mod = find(files, MOD, true) != null;
        boolean baseGame = find(files, BASE_GAME, true) != null;

        int parts = (engine ? 1 : 0) + (mod ? 1 : 0) + (baseGame ? 1 : 0);
        Status status = parts == 0 ? Status.NOT_FOUND
                      : isUnfinished(files) ? Status.UNFINISHED
                      : !engine ? Status.MISSING_ENGINE
                      : !mod ? Status.MISSING_MOD
                      : !baseGame ? Status.MISSING_BASE_GAME
                      : !program ? Status.NEEDS_DOWNLOAD
                      : Status.READY;
        return new GameFolder(status, parts == 0 ? null : folder, parts, updater, null);
    }

    /** True if the installer started on a folder with these files, but didn't get to its end. */
    public static boolean isUnfinished(File[] files) {
        File data = find(files, UNINSTALL_DATA, false);
        return data != null && data.length() == 0 || find(files, UNFINISHED, false) != null;
    }

    /** Creates a folder that counts as unfinished until {@link #forgetUnfinished}. */
    public static void createUnfinished(File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Can't create " + folder);
        new FileOutputStream(new File(folder, UNFINISHED)).close();
    }

    static boolean isSignOfUnfinished(File file) {
        return file.getName().equals(UNFINISHED);
    }

    /** For when the installation is done, or when the files that are missing come from elsewhere. */
    public static void forgetUnfinished(File folder) {
        new File(folder, UNFINISHED).delete();
        File data = new File(folder, UNINSTALL_DATA);
        if (data.length() == 0) data.delete();
    }

    /** True for the names of the mod team's installer, on its own or still in its ZIP. */
    public static boolean isInstallerName(String name) {
        String lower = name.toLowerCase(Locale.ENGLISH);
        return lower.startsWith("aotr") && lower.contains("installer") && (lower.endsWith(".exe") || lower.endsWith(".zip"));
    }

    private static boolean isGamePart(String name) {
        return name.equalsIgnoreCase(ENGINE) || name.equalsIgnoreCase(MOD) || name.equalsIgnoreCase(BASE_GAME);
    }

    /** Windows ignores upper and lower case in names, and Android storage may not. */
    private static File find(File[] files, String name, boolean folder) {
        if (files == null) return null;
        for (File file : files) {
            if (file.getName().equalsIgnoreCase(name) && file.isDirectory() == folder) return file;
        }
        return null;
    }
}
