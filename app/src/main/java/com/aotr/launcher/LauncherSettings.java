package com.aotr.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/** What the player chose in the launcher. */
final class LauncherSettings {
    static final long NO_DOWNLOAD = -1;

    private static final String GAME_FOLDER = "game_folder";
    private static final String OFFLINE = "offline";
    private static final String SHOW_FPS = "show_fps";
    private static final String SECOND_SCREEN = "second_screen";
    private static final String DOWNLOAD = "download";

    private final SharedPreferences preferences;

    LauncherSettings(Context context) {
        preferences = context.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    /** The folder that holds aotr, bfme2 and rotwk, or null before one is chosen. */
    File getGameFolder() {
        String path = preferences.getString(GAME_FOLDER, null);
        return path == null ? null : new File(path);
    }

    void setGameFolder(File folder) {
        preferences.edit().putString(GAME_FOLDER, folder.getPath()).apply();
    }

    boolean isOffline() {
        return preferences.getBoolean(OFFLINE, false);
    }

    void setOffline(boolean offline) {
        preferences.edit().putBoolean(OFFLINE, offline).apply();
    }

    boolean isShowFps() {
        return preferences.getBoolean(SHOW_FPS, true);
    }

    void setShowFps(boolean show) {
        preferences.edit().putBoolean(SHOW_FPS, show).apply();
    }

    boolean isSecondScreen() {
        return preferences.getBoolean(SECOND_SCREEN, true);
    }

    void setSecondScreen(boolean enabled) {
        preferences.edit().putBoolean(SECOND_SCREEN, enabled).apply();
    }

    long getDownload() {
        return preferences.getLong(DOWNLOAD, NO_DOWNLOAD);
    }

    void setDownload(long id) {
        preferences.edit().putLong(DOWNLOAD, id).apply();
    }
}
