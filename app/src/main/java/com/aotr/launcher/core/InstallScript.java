package com.aotr.launcher.core;

/**
 * Runs the mod's installer inside Windows: a small Windows script starts it, waits for it, writes
 * down how it ended, and closes Windows again.
 */
public final class InstallScript {
    /** The folder with the installer appears to Windows as this drive. */
    public static final String SOURCE_DRIVE = "I";
    /** Where the script and its results are kept, on drive C. */
    public static final String FOLDER = "aotr";
    public static final String SCRIPT = "install.vbs";
    public static final String RESULT = "result.txt";
    public static final String LOG = "install.log";
    /** The registry values the installer wrote. */
    public static final String REGISTRY = "aotr.reg";

    private static final String PATH = "C:\\" + FOLDER + "\\";
    public static final String PROGRAM = "C:\\windows\\system32\\wscript.exe";
    public static final String ARGUMENTS = PATH + SCRIPT;

    private InstallScript() {}

    /**
     * Without /SUPPRESSMSGBOXES, so that a problem halfway gives the player a chance to try again
     * instead of undoing everything.
     */
    public static String write(String installerName, String targetName) {
        String install = "\"" + SOURCE_DRIVE + ":\\" + installerName + "\" /SP- /SILENT /NORESTART"
                       + " \"/DIR=" + GameDrive.path(targetName) + "\" \"/LOG=" + PATH + LOG + "\"";
        String export = "regedit /E " + PATH + REGISTRY + " \"HKEY_LOCAL_MACHINE\\" + GameRegistry.AOTR + "\"";
        return String.join("\r\n",
            "On Error Resume Next",
            "Set shell = CreateObject(\"WScript.Shell\")",
            "' 1 shows a window, 0 hides it, and True waits until the program ends",
            "code = shell.Run(" + quote(install) + ", 1, True)",
            "' Right away, because Wine saves its registry only now and then",
            "shell.Run " + quote(export) + ", 0, True",
            "shell.Run \"cmd /c echo code \" & code & \" > " + PATH + RESULT + "\", 0, True",
            "' Ends the session, even if the installer left another program open",
            "shell.Run \"taskkill /F /IM explorer.exe\", 0, True",
            "");
    }

    /** A text in the script's language. Wine reads scripts as plain ASCII, so other letters go in by number. */
    static String quote(String text) {
        StringBuilder result = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"') result.append("\"\"");
            else if (c >= ' ' && c < 127) result.append(c);
            else result.append("\" & ChrW(").append((int)c).append(") & \"");
        }
        return result.append('"').toString();
    }
}
