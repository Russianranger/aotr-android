package com.aotr.launcher.core;

import java.util.Arrays;
import java.util.regex.Pattern;

/** How the mod's own launcher ended, from what {@link UpdateScript} wrote down. */
public final class UpdateResult {
    private static final String PYTHON_ERROR = "Traceback (most recent call last):";
    private static final int LONGEST_PROBLEM = 300;
    /**
     * The launcher that comes with version 9.2.0 takes four values from the mod's server. Since December 2026, the
     * server sends six: the engine got a version and a checksum of its own.
     */
    private static final Pattern TOO_MANY_VALUES = Pattern.compile("TypeError: Version\\.__init__\\(\\) takes \\d+ positional arguments but \\d+ were given");

    /** True if it crashed. False if it was closed, or if the player left before that. */
    public final boolean crashed;
    /** The error it reported at last, or null if it didn't report any. */
    public final String problem;
    /** True if it can't read what the mod's server sends today. No setting helps then, only a newer launcher. */
    public final boolean isTooOld;

    private UpdateResult(boolean crashed, String problem) {
        this.crashed = crashed;
        this.problem = problem;
        this.isTooOld = problem != null && TOO_MANY_VALUES.matcher(problem).find();
    }

    /** Takes the contents of the two files, or null for one that isn't there. */
    public static UpdateResult read(byte[] result, byte[] log) {
        Integer code = InstallResult.readCode(result);
        // Windows ends a crashed program with a number like c0000409, which is below zero. The launcher may choose others itself
        if (code == null || code >= 0) return new UpdateResult(false, null);
        String problem = findProblem(InstallResult.toText(log).trim().split("\n"));
        if (problem.length() > LONGEST_PROBLEM) problem = problem.substring(0, LONGEST_PROBLEM) + "\u2026";
        return new UpdateResult(true, problem.isEmpty() ? null : problem);
    }

    /** The launcher is written in Python, which first lists where it was, with an indent, and then says what went wrong. */
    private static String findProblem(String[] lines) {
        int start = lines.length - 1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith(PYTHON_ERROR)) continue;
            int next = i + 1;
            while (next < lines.length && (lines[next].isEmpty() || Character.isWhitespace(lines[next].charAt(0)))) next++;
            if (next < lines.length) start = next;
        }
        return String.join("\n", Arrays.asList(lines).subList(start, lines.length)).trim();
    }
}
