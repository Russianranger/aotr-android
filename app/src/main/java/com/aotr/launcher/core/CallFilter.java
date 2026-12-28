package com.aotr.launcher.core;

/**
 * Inno Setup changes programs before it packs them, because they pack better that way: a jump or a call
 * then says where it goes from the start of the file, instead of from where it is. This changes it back.
 */
final class CallFilter {
    /** Works on blocks of this size, each on its own. */
    static final int BLOCK = 1 << 16;

    private CallFilter() {}

    /** The position is where the data starts in its file, and has to be the start of a block. */
    static void undo(byte[] data, int length, int position) {
        for (int start = 0; start < length; start += BLOCK) undo(data, start, Math.min(BLOCK, length - start), position + start);
    }

    private static void undo(byte[] data, int start, int length, int position) {
        // The last bytes can't hold a whole instruction
        int end = start + length - 4;
        for (int i = start; i < end; i++) {
            if ((data[i] & 0xfe) != 0xe8) continue;
            i++;
            if (data[i + 3] == 0 || data[i + 3] == -1) {
                int address = position + (i - start) + 4 & 0xffffff;
                int value = (data[i] & 0xff | (data[i + 1] & 0xff) << 8 | (data[i + 2] & 0xff) << 16) - address;
                if ((value & 0x800000) != 0) data[i + 3] = (byte)~data[i + 3];
                data[i] = (byte)value;
                data[i + 1] = (byte)(value >> 8);
                data[i + 2] = (byte)(value >> 16);
            }
            i += 3;
        }
    }
}
