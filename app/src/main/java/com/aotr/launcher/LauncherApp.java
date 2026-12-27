package com.aotr.launcher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import com.winlator.XServerDisplayActivity;

/** Opens the second screen with each game session and closes it again, without changing Winlator's own screen. */
public final class LauncherApp extends Application implements Application.ActivityLifecycleCallbacks {
    private SecondScreen secondScreen;

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (!(activity instanceof XServerDisplayActivity) || !new LauncherSettings(this).isSecondScreen()) return;
        closeSecondScreen();
        secondScreen = SecondScreen.open((XServerDisplayActivity)activity);
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (activity instanceof XServerDisplayActivity) closeSecondScreen();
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
