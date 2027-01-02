package com.aotr.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import com.winlator.XServerDisplayActivity;

/**
 * Does what has to happen while a Windows session is on the screen, without changing Winlator's own code:
 * keeps a log, tells DXVK what the game needs, and opens the second screen.
 */
public final class LauncherApp extends Application implements Application.ActivityLifecycleCallbacks {
    private SecondScreen secondScreen;

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (!(activity instanceof XServerDisplayActivity)) return;
        SessionLog.start((XServerDisplayActivity)activity);
        DrawingSettings.apply((XServerDisplayActivity)activity);
        if (!new LauncherSettings(this).isSecondScreen()) return;
        closeSecondScreen();
        secondScreen = SecondScreen.open((XServerDisplayActivity)activity);
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (!(activity instanceof XServerDisplayActivity)) return;
        SessionLog.note("The player went somewhere else");
        closeSecondScreen();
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
