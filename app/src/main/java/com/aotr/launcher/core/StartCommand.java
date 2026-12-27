package com.aotr.launcher.core;

/** The command that starts the game, in the form Winlator keeps it: a desktop shortcut. */
public final class StartCommand {
    /** Starts the game without the mod team's own launcher, which is a separate Windows app. */
    public static final String PROGRAM = GameDrive.path(GameFolder.ENGINE, GameFolder.STARTER);
    public static final String ARGUMENTS = "-mod " + GameDrive.path(GameFolder.MOD);

    private StartCommand() {}

    public static String shortcut(String title) {
        return "[Desktop Entry]\n"
             + "Name=" + title + "\n"
             + "Exec=wine " + escape(PROGRAM) + "\n"
             + "Type=Application\n"
             + "StartupWMClass=" + GameFolder.STARTER + "\n";
    }

    /** Wine writes each backslash in a shortcut four times and puts two in front of a space. */
    static String escape(String windowsPath) {
        return windowsPath.replace("\\", "\\\\\\\\").replace(" ", "\\\\ ");
    }
}
