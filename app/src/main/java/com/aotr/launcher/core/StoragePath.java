package com.aotr.launcher.core;

import java.io.File;

/** Turns the ids Android's file picker uses into real paths, which Windows programs need. */
public final class StoragePath {
    private StoragePath() {}

    /**
     * "primary:Games/AotR" is a folder in the device's own storage, and "1A2B-3C4D:AotR" is one on
     * an SD card. Returns null for ids that don't stand for a place in storage.
     */
    public static File fromDocumentId(String id, File primaryStorage) {
        if (id == null) return null;
        if (id.startsWith("raw:/")) return new File(id.substring(4));

        int colon = id.indexOf(':');
        if (colon <= 0) return null;
        String volume = id.substring(0, colon);
        String path = id.substring(colon + 1);

        File base;
        if (volume.equalsIgnoreCase("primary")) base = primaryStorage;
        else if (volume.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) base = new File("/storage", volume);
        else return null;
        return path.isEmpty() ? base : new File(base, path);
    }
}
