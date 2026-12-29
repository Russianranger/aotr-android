package com.aotr.launcher.core;

/**
 * Runs the mod's own launcher, which updates the game, with a small Windows script: it keeps what the
 * launcher reports about an error, and writes down how it ended. Without this, a crash leaves nothing
 * but a number.
 */
public final class UpdateScript {
    /** In the same folder on drive C as {@link InstallScript}. */
    public static final String SCRIPT = "update.vbs";
    public static final String RESULT = InstallScript.RESULT;
    public static final String LOG = "update.log";
    public static final String PROGRAM = InstallScript.PROGRAM;
    public static final String ARGUMENTS = InstallScript.PATH + SCRIPT;

    private UpdateScript() {}

    /**
     * Only errors go to the file. With a file for its normal output as well, the launcher could crash while
     * printing: Python doesn't know every letter there.
     */
    public static String write() {
        // The launcher is made with Qt, which otherwise keeps its messages to itself if there is no console
        String update = "cmd /c set QT_FORCE_STDERR_LOGGING=1& cd /d " + GameDrive.path() + "& " + StartCommand.UPDATER
                      + " 2> " + InstallScript.PATH + LOG;
        return String.join("\r\n",
            "On Error Resume Next",
            "Set shell = CreateObject(\"WScript.Shell\")",
            "' 0 hides the window of cmd, but not the launcher's, and True waits until it is closed",
            "code = shell.Run(" + InstallScript.quote(update) + ", 0, True)",
            "shell.Run \"cmd /c echo code \" & code & \" > " + InstallScript.PATH + RESULT + "\", 0, True",
            // The session stays open as long as there is a program in it. The launcher may have started itself again
            "");
    }
}
