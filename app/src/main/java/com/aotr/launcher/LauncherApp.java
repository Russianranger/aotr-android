package com.aotr.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;

import com.aotr.launcher.core.CaseMarkers;
import com.winlator.XServerDisplayActivity;

import java.io.File;

/**
 * Does what has to happen while a Windows session is on the screen, without changing Winlator's own code:
 * keeps a log, opens the second screen, and helps the mod's installer along.
 */
public final class LauncherApp extends Application implements Application.ActivityLifecycleCallbacks {
    private static final long MARK_EVERY_MS = 15000;
    private SecondScreen secondScreen;
    private volatile Thread marker;

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (!(activity instanceof XServerDisplayActivity)) return;
        SessionLog.start((XServerDisplayActivity)activity);
        LauncherSettings settings = new LauncherSettings(this);
        if (settings.isInstallingInWindows()) markFolders(settings.getInstallTarget());
        if (!settings.isSecondScreen()) return;
        closeSecondScreen();
        secondScreen = SecondScreen.open((XServerDisplayActivity)activity);
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (!(activity instanceof XServerDisplayActivity)) return;
        SessionLog.note("The player went somewhere else");
        closeSecondScreen();
        marker = null;
    }

    /** Marks the folders that the installer creates, soon after it has created them. It gets much faster that way. */
    private void markFolders(File root) {
        marker = new Thread(() -> {
            while (marker == Thread.currentThread()) {
                CaseMarkers.add(root);
                SystemClock.sleep(MARK_EVERY_MS);
            }
        }, "FolderMarker");
        marker.start();
    }

    private void closeSecondScreen() {
        if (secondScreen != null) secondScreen.dismiss();
        secondScreen = null;
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

    @Override
    public void onActivityResumed(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

    @Override
    public void onActivityDestroyed(Activity activity) {}
}
