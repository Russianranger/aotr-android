package com.aotr.launcher.core;

/**
 * Starts the game through a small Windows program of ours, which can load the BFME2 Accelerator into it, and note
 * what keeps it busy. That one is in app/src/main/windows, and describes what it writes.
 */
public final class HelperCommand {
    /** On drive C. */
    public static final String FOLDER = "aotr-helper";
    /** What our program writes in the same folder: what it did, and what kept the game busy. */
    public static final String NOTES = "helper.txt", MEASURED = "measured.txt";
    /** What the add-on writes there. */
    public static final String ADDON_LOG = "bfme2_accel.log";
    /** Where it keeps textures that are ready for the graphics chip. */
    public static final String ADDON_TEXTURES = "texcache";
    static final String PROGRAM = "C:\\" + FOLDER + "\\helper.exe";

    private HelperCommand() {}

    /** The same start as in this shortcut, with the player's settings for it, but through our program. */
    public static String shortcut(String title, String original, boolean accelerate, boolean measure) {
        String tasks = accelerate && measure ? "accelerate,measure" : accelerate ? "accelerate" : "measure";
        StringBuilder text = new StringBuilder();
        for (String line : original.split("\n")) {
            if (line.startsWith("Name=")) line = "Name=" + title;
            else if (line.startsWith("Exec=")) line = "Exec=wine " + StartCommand.escape(PROGRAM);
            else if (line.startsWith("execArgs=")) line = "execArgs=" + tasks + " " + StartCommand.PROGRAM + " " + line.substring("execArgs=".length());
            text.append(line).append('\n');
        }
        return text.toString();
    }
}
