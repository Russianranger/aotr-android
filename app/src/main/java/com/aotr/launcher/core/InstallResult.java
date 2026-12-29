package com.aotr.launcher.core;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How the mod's installer ended, from what {@link InstallScript} and the installer itself wrote down. */
public final class InstallResult {
    private static final Pattern CODE = Pattern.compile("code (-?\\d+)");
    /** The installer's log repeats its messages with an indent. Yes/No is a question, not a problem. */
    private static final Pattern MESSAGE = Pattern.compile("essage box \\((?!Yes)[^)]*\\):\\s*\n((?: {20,}.*\n)+)");

    /** True if the installer ran to its end without giving up. */
    public final boolean succeeded;
    /** The last problem that the installer reported, or null if it was simply closed. */
    public final String problem;

    private InstallResult(boolean succeeded, String problem) {
        this.succeeded = succeeded;
        this.problem = problem;
    }

    /** Takes the contents of the two files, or null for one that isn't there. */
    public static InstallResult read(byte[] result, byte[] log) {
        Integer code = readCode(result);
        if (code != null && code == 0) return new InstallResult(true, null);

        String problem = null;
        Matcher message = MESSAGE.matcher(toText(log));
        while (message.find()) problem = message.group(1);
        return new InstallResult(false, problem == null ? null : problem.trim().replaceAll(" *\n *", "\n").replaceAll("\n{2,}", "\n"));
    }

    /** The number a program ended with, or null if it didn't get to its end. */
    static Integer readCode(byte[] result) {
        Matcher code = CODE.matcher(toText(result));
        return code.find() ? (Integer)(int)Long.parseLong(code.group(1)) : null;
    }

    static String toText(byte[] file) {
        return file == null ? "" : new String(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
