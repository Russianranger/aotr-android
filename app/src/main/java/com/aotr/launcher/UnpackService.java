package com.aotr.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import com.aotr.launcher.core.NativeLzma;
import com.aotr.launcher.core.Unpacking;
import com.winlator.R;
import com.winlator.widget.LogView;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.util.Date;

/** Runs an installation in the background, so that the player can do something else in the meantime. */
public final class UnpackService extends Service {
    private static final String TAG = "AotrUnpack";
    private static final String CHANNEL = "installation";
    private static final int NOTIFICATION = 7001;
    private static final long REFRESH_MS = 1000;
    private static volatile Unpacking current;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** The installation that is running, or that has ended but wasn't looked at yet. Null if there is none. */
    static Unpacking getCurrent() {
        return current;
    }

    static void start(Context context, Unpacking unpacking) {
        current = unpacking;
        context.startForegroundService(new Intent(context, UnpackService.class));
    }

    /** For when the player has seen the result. */
    static void forget(Context context) {
        current = null;
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
    }

    static File getLogFile() {
        return new File(LogView.getLogFile().getParentFile(), "install-log.txt");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Without a sound: the progress is only there for those who look for it
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, getString(R.string.launcher_installing), NotificationManager.IMPORTANCE_LOW));
        Unpacking unpacking = current;
        startForeground(NOTIFICATION, describe(unpacking));
        if (unpacking == null) stopSelf();
        else {
            refresh(unpacking);
            new Thread(() -> run(unpacking), "Unpacking").start();
        }
        return START_NOT_STICKY;
    }

    private void run(Unpacking unpacking) {
        PowerManager.WakeLock awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aotr:installation");
        awake.acquire();
        try {
            unpacking.run(NativeLzma::new, Runtime.getRuntime().availableProcessors());
            writeLog(unpacking);
        }
        finally {
            awake.release();
        }
        handler.post(() -> {
            handler.removeCallbacksAndMessages(null);
            stopForeground(true);
            if (current == unpacking) getSystemService(NotificationManager.class).notify(NOTIFICATION, describe(unpacking));
            stopSelf();
        });
    }

    private void refresh(Unpacking unpacking) {
        handler.postDelayed(() -> {
            getSystemService(NotificationManager.class).notify(NOTIFICATION, describe(unpacking));
            refresh(unpacking);
        }, REFRESH_MS);
    }

    private Notification describe(Unpacking unpacking) {
        boolean running = unpacking == null || unpacking.getState() == Unpacking.State.RUNNING;
        boolean done = !running && unpacking.getState() == Unpacking.State.DONE;
        // The same as the app's icon does: it goes back to where the player left off
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(running ? android.R.drawable.stat_sys_download : android.R.drawable.stat_sys_download_done)
            .setContentTitle(getText(running ? R.string.launcher_installing : done ? R.string.launcher_install_done_title : R.string.launcher_install_failed_title))
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(true)
            .setOngoing(running)
            .setAutoCancel(!running);
        if (running && unpacking != null) {
            builder.setContentText(GameInstall.describeProgress(this, unpacking)).setProgress(100, unpacking.getPercent(), unpacking.getDone() == 0);
        }
        return builder.build();
    }

    /** Next to Winlator's log, where players and we can find it. */
    private void writeLog(Unpacking unpacking) {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        }
        catch (PackageManager.NameNotFoundException e) {
            // Can't happen: it is our own name
        }
        try (Writer writer = new FileWriter(getLogFile())) {
            writer.write("Age of the Ring for Android " + version + ", " + new Date() + "\n" + unpacking.describe());
        }
        catch (IOException e) {
            Log.w(TAG, "Couldn't write the log", e);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
