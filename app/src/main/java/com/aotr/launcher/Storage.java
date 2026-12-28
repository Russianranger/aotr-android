package com.aotr.launcher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.text.format.Formatter;

import com.winlator.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The device's shared storage and SD cards, as real folders. */
final class Storage {
    static final String[] PERMISSIONS = {Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE};

    private Storage() {}

    static boolean isAllowed(Context context) {
        for (String permission : PERMISSIONS) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    /** The top folders of the device's own storage and of each SD card, in that order. */
    static List<File> getPlaces(Context context) {
        List<File> places = new ArrayList<>();
        for (File appFolder : context.getExternalFilesDirs(null)) {
            if (appFolder == null) continue;
            int end = appFolder.getPath().indexOf("/Android/data/");
            if (end > 0) places.add(new File(appFolder.getPath().substring(0, end)));
        }
        return places;
    }

    /** Some versions of Android let an app read an SD card but not write to it. */
    static boolean canWrite(File place) {
        File test = new File(place, ".aotr-" + System.currentTimeMillis());
        return test.mkdir() && test.delete();
    }

    /** For example: This device (98 GB free). */
    static String describe(Context context, File place, boolean internal) {
        String name = context.getString(internal ? R.string.launcher_browser_internal : R.string.launcher_browser_card);
        String free = Formatter.formatShortFileSize(context, place.getUsableSpace());
        return name + "  (" + context.getString(R.string.launcher_browser_free, free) + ")";
    }
}
