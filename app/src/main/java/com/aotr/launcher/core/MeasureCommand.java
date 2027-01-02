package com.aotr.launcher.core;

/**
 * Starts the game through a small Windows program of ours, which notes what keeps it busy. That one is in
 * app/src/main/windows/measure.c, and describes what it writes.
 */
public final class MeasureCommand {
    /** On drive C. */
    public static final String FOLDER = "aotr-measure";
    /** What the program writes, in the same folder. */
    public static final String RESULT = "measured.txt";
    static final String PROGRAM = "C:\\" + FOLDER + "\\measure.exe";

    private MeasureCommand() {}

    /** The same start as in this shortcut, with the player's settings for it, but through our program. */
    public static String shortcut(String title, String original) {
        StringBuilder text = new StringBuilder();
        for (String line : original.split("\n")) {
            if (line.startsWith("Name=")) line = "Name=" + title;
            else if (line.startsWith("Exec=")) line = "Exec=wine " + StartCommand.escape(PROGRAM);
            else if (line.startsWith("execArgs=")) line = "execArgs=" + StartCommand.PROGRAM + " " + line.substring("execArgs=".length());
            text.append(line).append('\n');
        }
        return text.toString();
    }
}
