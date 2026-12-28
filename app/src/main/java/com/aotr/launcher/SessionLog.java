package com.aotr.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.Formatter;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.aotr.launcher.core.CappedLog;
import com.aotr.launcher.core.FpsMeter;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.core.CPUStatus;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.ProcessHelper;
import com.winlator.widget.FrameRating;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Keeps a log of each Windows session, for {@link LogExport}: what was started with which settings, what the
 * programs report, and how fast the game runs. The last few logs stay in the app's own folder.
 */
public final class SessionLog {
    private static final String TAG = "AotrSession";
    private static final int KEPT = 4;
    /** A log takes up to three times as much. */
    private static final int PART_SIZE = 64 << 10;
    private static final long STATUS_EVERY_MS = 60000;
    /** Only one session runs in a process: Winlator restarts the app after each. */
    private static volatile SessionLog current;

    private final Context context;
    private final CappedLog log;
    private final boolean countsFps;
    private final FpsMeter fps = new FpsMeter();
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss ", Locale.ENGLISH);
    /** Winlator recognizes the callback by its object, so there has to be only one. */
    private final Callback<String> onOutput = this::add;

    /** For when a session opens, or comes back to the screen. */
    static void start(XServerDisplayActivity activity) {
        try {
            if (current != null) current.add("The player came back");
            else current = new SessionLog(activity);
            askForErrors(activity);
            ProcessHelper.addDebugCallback(current.onOutput);
        }
        catch (IOException | RuntimeException e) {
            // No reason not to play
            Log.w(TAG, "This session has no log", e);
        }
    }

    /** Has Wine report errors, which Winlator turns off, unless the player chose what to report. */
    private static void askForErrors(XServerDisplayActivity activity) {
        Container container = activity.getContainer();
        if (container == null || new EnvVars(container.getEnvVars()).has("WINEDEBUG")) return;
        if (PreferenceManager.getDefaultSharedPreferences(activity).getBoolean("enable_wine_debug", false)) return;
        activity.getOverrideEnvVars().put("WINEDEBUG", "fixme-all");
    }

    /** Adds a line to the log of the running session, if there is one. */
    static void note(String line) {
        if (current != null) current.add(line);
    }

    /** Winlator's frame counter calls this about twice a second while the picture changes. */
    public static void addFrames(int frames, long millis) {
        SessionLog log = current;
        if (log != null) log.fps.add(frames, millis);
    }

    /** The logs of the last sessions, newest first. */
    static List<File> getFiles(Context context) {
        File[] files = getFolder(context).listFiles((folder, name) -> name.endsWith(".txt"));
        if (files == null) return Collections.emptyList();
        Arrays.sort(files, Comparator.comparing(File::getName).reversed());
        return Arrays.asList(files);
    }

    private static File getFolder(Context context) {
        return new File(context.getFilesDir(), "sessions");
    }

    private SessionLog(XServerDisplayActivity activity) throws IOException {
        context = activity.getApplicationContext();
        List<File> older = getFiles(context);
        for (int i = KEPT - 1; i < older.size(); i++) CappedLog.delete(older.get(i));
        File folder = getFolder(context);
        folder.mkdirs();
        log = new CappedLog(new File(folder, "session-" + System.currentTimeMillis() + ".txt"), PART_SIZE);

        Date now = new Date();
        add(new SimpleDateFormat("EEEE d MMMM yyyy, Z", Locale.ENGLISH).format(now) + ", version " + LogExport.getVersion(context));
        add("Starting " + getTitle(activity.getIntent()));
        LauncherSettings settings = new LauncherSettings(context);
        add("Offline " + settings.isOffline() + ", FPS counter " + settings.isShowFps() + ", second screen " + settings.isSecondScreen());
        Container container = activity.getContainer();
        if (container != null) describe(container);
        countsFps = container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal();
        new Thread(this::watch, "SessionLog").start();
        // Winlator ends the app after a session. Without this line at the end, something else did
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            String speed = fps.take();
            if (speed != null) add(speed);
            add("The session ended");
        }));
    }

    private static String getTitle(Intent intent) {
        String path = intent.getStringExtra("shortcut_path");
        if (path == null) path = intent.getStringExtra("exec_path");
        return path == null ? "the Windows desktop" : FileUtils.getBasename(path);
    }

    private void describe(Container container) {
        add("Screen " + container.getScreenSize() + ", graphics " + container.getGraphicsDriver() + " (" + container.getGraphicsDriverConfig() + ")");
        add("DirectX " + container.getDXWrapper() + " (" + container.getDXWrapperConfig() + "), sound " + container.getAudioDriver());
        String cores = container.getCPUList(), coresFor32Bit = container.getCPUListWoW64();
        add("Box64 preset " + container.getBox64Preset() + ", processor cores " + (cores == null ? "all" : cores)
            + ", for 32-bit programs " + (coresFor32Bit == null ? "all" : coresFor32Bit));
        add("Environment " + container.getEnvVars());
    }

    /** Never fails: the programs' output has to be read on, or they would wait for that forever. */
    private void add(String line) {
        try {
            String now;
            synchronized (time) {
                now = time.format(new Date());
            }
            log.add(now, line);
        }
        catch (IOException | RuntimeException e) {
            Log.w(TAG, line, e);
        }
    }

    private void watch() {
        while (true) {
            SystemClock.sleep(STATUS_EVERY_MS);
            try {
                addStatus();
            }
            catch (RuntimeException e) {
                Log.w(TAG, "Couldn't look at the device", e);
            }
        }
    }

    private void addStatus() {
        String speed = countsFps ? fps.take() : "FPS not counted";
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        context.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        int clockSpeed = 0;
        for (short each : CPUStatus.getCurrentClockSpeeds()) clockSpeed = Math.max(clockSpeed, each);
        int heat = Build.VERSION.SDK_INT >= 29 ? context.getSystemService(PowerManager.class).getCurrentThermalStatus() : 0;
        add((speed == null ? "No new pictures" : speed) + ", " + Formatter.formatShortFileSize(context, memory.availMem) + " of memory free"
            + ", fastest core at " + CPUStatus.formatClockSpeed(clockSpeed) + (heat > 0 ? ", heat level " + heat + " of 6" : ""));
    }
}
