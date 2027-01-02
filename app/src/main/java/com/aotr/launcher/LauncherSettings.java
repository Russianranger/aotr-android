package com.aotr.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

/** What the player chose in the launcher. */
final class LauncherSettings {
    static final long NO_DOWNLOAD = -1;

    private static final String GAME_FOLDER = "game_folder";
    private static final String OFFLINE = "offline";
    private static final String SHOW_FPS = "show_fps";
    private static final String SECOND_SCREEN = "second_screen";
    private static final String ACCELERATED = "accelerated";
    private static final String MEASURING = "measuring";
    private static final String DOWNLOAD = "download";
    private static final String INSTALLER = "installer";
    private static final String INSTALL_TARGET = "install_target";
    private static final String INSTALL_IN_WINDOWS = "install_in_windows";
    private static final String UPDATING = "updating";

    private final SharedPreferences preferences;

    LauncherSettings(Context context) {
        preferences = context.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    /** The folder that holds aotr, bfme2 and rotwk, or null before one is chosen. */
    File getGameFolder() {
        return getFile(GAME_FOLDER);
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

    /** Whether the game runs with the BFME2 Accelerator. */
    boolean isAccelerated() {
        return preferences.getBoolean(ACCELERATED, false);
    }

    void setAccelerated(boolean accelerated) {
        preferences.edit().putBoolean(ACCELERATED, accelerated).apply();
    }

    /** Whether the next game notes what keeps it busy, for the log. */
    boolean isMeasuring() {
        return preferences.getBoolean(MEASURING, false);
    }

    void setMeasuring(boolean measuring) {
        preferences.edit().putBoolean(MEASURING, measuring).apply();
    }

    long getDownload() {
        return preferences.getLong(DOWNLOAD, NO_DOWNLOAD);
    }

    void setDownload(long id) {
        preferences.edit().putLong(DOWNLOAD, id).apply();
    }

    /** The installer that is running, or whose result hasn't been picked up yet. Null otherwise. */
    File getInstaller() {
        return getFile(INSTALLER);
    }

    /** The folder that installer puts the game in. */
    File getInstallTarget() {
        return getFile(INSTALL_TARGET);
    }

    /** Whether that installer runs in Windows. Otherwise the app unpacks it, which test builds up to 52 couldn't do. */
    boolean isInstallingInWindows() {
        return getInstaller() != null && preferences.getBoolean(INSTALL_IN_WINDOWS, true);
    }

    void setInstallation(File installer, File target, boolean inWindows) {
        preferences.edit()
            .putString(INSTALLER, installer.getPath())
            .putString(INSTALL_TARGET, target.getPath())
            .putBoolean(INSTALL_IN_WINDOWS, inWindows)
            .apply();
    }

    void forgetInstallation() {
        preferences.edit().remove(INSTALLER).remove(INSTALL_TARGET).remove(INSTALL_IN_WINDOWS).apply();
    }

    /** Whether the mod's launcher is running, or its result hasn't been picked up yet. */
    boolean isUpdating() {
        return preferences.getBoolean(UPDATING, false);
    }

    void setUpdating(boolean updating) {
        preferences.edit().putBoolean(UPDATING, updating).apply();
    }

    /** Everything above by its name, for the log export. */
    Map<String, Object> getAll() {
        return new TreeMap<>(preferences.getAll());
    }

    private File getFile(String name) {
        String path = preferences.getString(name, null);
        return path == null ? null : new File(path);
    }
}
