package com.aotr.launcher.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/**
 * Makes Windows programs find files faster in Android's shared storage.
 *
 * Windows ignores upper and lower case in names. When a program asks for a file that isn't there, Wine therefore
 * reads the whole folder, to see if the file is there under another spelling. In a folder with thousands of files
 * that takes a tenth of a second, every time. Android's shared storage ignores upper and lower case by itself, so
 * there is nothing to find that way. This tells Wine, and makes it skip that in all cases.
 *
 * Wine is open source, but Winlator doesn't publish its own version of it, so this changes the finished
 * library. docs/DEVELOPMENT.md shows the same changes in Wine's source.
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

    /**
     * Wine only believes that a folder ignores upper and lower case if it holds a file named .ciopfs. That comes from
     * another file system with the same habit. With this, Wine looks for "." instead, and that is every folder. It
     * only asks this about storage that goes through FUSE, like Android's shared storage and SD cards.
     */
    private static final Change EVERY_FOLDER = new Change(0x73e44, "2e63696f70667300", "2e00696f70667300");

    private WinePatch() {}

    /**
     * Changes the library, or changes it back for storage that tells upper and lower case apart. Returns true if it
     * is as it should be now. Leaves other versions of it alone.
     */
    public static boolean apply(File library, boolean ignoresCase) {
        try (RandomAccessFile file = new RandomAccessFile(library, "rw")) {
            if (!isKnown(file, EVERY_FOLDER)) return false;
            for (Change change : CHANGES) if (!isKnown(file, change)) return false;
            // These two only matter in folders that ignore upper and lower case
            for (Change change : CHANGES) write(file, change, change.after);
            write(file, EVERY_FOLDER, ignoresCase ? EVERY_FOLDER.after : EVERY_FOLDER.before);
            return true;
        }
        catch (IOException e) {
            return false;
        }
    }

    private static boolean isKnown(RandomAccessFile file, Change change) throws IOException {
        byte[] found = read(file, change);
        return Arrays.equals(found, change.before) || Arrays.equals(found, change.after);
    }

    private static void write(RandomAccessFile file, Change change, byte[] wanted) throws IOException {
        if (Arrays.equals(read(file, change), wanted)) return;
        file.seek(change.position);
        file.write(wanted);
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
