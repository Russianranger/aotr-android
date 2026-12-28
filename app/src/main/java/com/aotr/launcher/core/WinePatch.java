package com.aotr.launcher.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/**
 * Makes Winlator's copy of Wine trust the folders that {@link CaseMarkers} marked in all cases. By itself it
 * still reads the whole folder for names of up to eight letters, and when a program lists a single file.
 *
 * Wine is open source, but Winlator doesn't publish its own version of it, so this changes the finished
 * library. docs/DEVELOPMENT.md shows the same change in Wine's source.
 */
public final class WinePatch {
    /** Inside the folder that holds the Windows layer. */
    public static final String LIBRARY = "opt/wine/lib/wine/x86_64-unix/ntdll.so";

    private static final class Change {
        final int position;
        final byte[] before, after;

        Change(int position, String before, String after) {
            this.position = position;
            this.before = bytes(before);
            this.after = bytes(after);
        }
    }

    /** Instructions for 64-bit PC processors. */
    private static final Change[] CHANGES = {
        // find_file_in_dir: only names like PROGRA~1 need a look at the whole folder. The last three instructions
        // belong to the second change. They fit here, because this replaces a step that never works on Android
        new Change(0x21800,
            "488b7424108b7c2418ba0000010031c0e8cbaafeff4189c583f8ff0f84d5fcffff4c8da4249003000089c7be",
            "83fb087c0f488b3c2466837f087e0f84e2fcffff4531f6e9c4fcffff41807e047e0f8471ecffffe94ee7ffff"),
        // read_directory_data: first look for the exact name, and only read the folder if that can help
        new Change(0x2060b,
            "488d353b380500bf9cffffffc684048002000000e88cb3ffff84c00f846cfeffff488db424c00000004c89f7e8d4bffeff83f8ff0f8453feffff",
            "c684048002000000488db424c00000004c89f7e8edbffeff85c0741e488d351f380500bf9cffffffe878b3ffff84c00f8558feffffe9d7110000")
    };

    private WinePatch() {}

    /** Returns true if the library has the changes now. Leaves other versions of it alone. */
    public static boolean apply(File library) {
        try (RandomAccessFile file = new RandomAccessFile(library, "rw")) {
            for (Change change : CHANGES) {
                byte[] found = read(file, change);
                if (!Arrays.equals(found, change.before) && !Arrays.equals(found, change.after)) return false;
            }
            for (Change change : CHANGES) {
                if (Arrays.equals(read(file, change), change.after)) continue;
                file.seek(change.position);
                file.write(change.after);
            }
            return true;
        }
        catch (IOException e) {
            return false;
        }
    }

    private static byte[] read(RandomAccessFile file, Change change) throws IOException {
        byte[] found = new byte[change.before.length];
        if (file.length() < change.position + found.length) return found;
        file.seek(change.position);
        file.readFully(found);
        return found;
    }

    private static byte[] bytes(String digits) {
        byte[] result = new byte[digits.length() / 2];
        for (int i = 0; i < result.length; i++) result[i] = (byte)Integer.parseInt(digits.substring(2 * i, 2 * i + 2), 16);
        return result;
    }
}
