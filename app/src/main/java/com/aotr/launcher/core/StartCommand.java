package com.aotr.launcher.core;

/** The commands that start and update the game, and the form Winlator keeps them in: a desktop shortcut. */
public final class StartCommand {
    /** Starts the game without the mod team's own launcher, which is a separate Windows app. */
    public static final String PROGRAM = GameDrive.path(GameFolder.ENGINE, GameFolder.STARTER);
    public static final String ARGUMENTS = "-mod " + GameDrive.path(GameFolder.MOD);
    /** That launcher. It finds and downloads new versions. */
    public static final String UPDATER = GameDrive.path(GameFolder.UPDATER);

    private StartCommand() {}

    public static String shortcut(String title, String program) {
        return "[Desktop Entry]\n"
             + "Name=" + title + "\n"
             + "Exec=wine " + escape(program) + "\n"
             + "Type=Application\n"
             + "StartupWMClass=" + program.substring(program.lastIndexOf('\\') + 1) + "\n";
    }

    /** Wine writes each backslash in a shortcut four times and puts two in front of a space. */
    static String escape(String windowsPath) {
        return windowsPath.replace("\\", "\\\\\\\\").replace(" ", "\\\\ ");
    }
}
