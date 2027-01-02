package com.aotr.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.text.format.Formatter;
import android.view.Display;
import android.view.InputDevice;

import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.aotr.launcher.core.CappedLog;
import com.aotr.launcher.core.EngineBuild;
import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameRegistry;
import com.aotr.launcher.core.HelperCommand;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.LogReport;
import com.aotr.launcher.core.SpeedLog;
import com.aotr.launcher.core.Unpacking;
import com.aotr.launcher.core.UpdateScript;
import com.winlator.R;
import com.winlator.container.Container;
import com.winlator.core.CPUStatus;
import com.winlator.core.FileUtils;
import com.winlator.core.StreamUtils;
import com.winlator.widget.LogView;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Puts everything that helps to look into a problem in one text file, and opens Android's share screen for it.
 * Leaves out the registry, because it holds serial numbers.
 */
final class LogExport {
    private static final int LONGEST_FILE = 64 << 10;
    private static final int LONGEST_ANDROID_LOG = 200 << 10;
    private static final int LONGEST_MEASUREMENT = 500 << 10;
    private static final int LONGEST_ADDON_LOG = 200 << 10;
    private static final int MOST_FILES = 8;
    private static final int MOST_LISTED = 20;
    private static final String[] PROGRAMS = {"AotR_Launcher.exe", "rotwk/lotrbfme2ep1.exe", "rotwk/game.dat"};
    private static final long OLDEST_LOG_MS = 14 * 24 * 60 * 60 * 1000L;

    private interface Part {
        void add(LogReport report) throws Exception;
    }

    private LogExport() {}

    /** Writes the file to Documents/AotR Android. Takes a moment. */
    static File write(Context context, LauncherSettings settings) throws IOException {
        Date now = new Date();
        LogReport report = new LogReport().section("Age of the Ring for Android " + getVersion(context))
            .line(new SimpleDateFormat("EEEE d MMMM yyyy, HH:mm:ss Z", Locale.ENGLISH).format(now))
            .line("Look through this before you post it in public. It holds the names of some files and folders, and what programs reported.");

        add(report, "Device", (part) -> addDevice(context, part));
        add(report, "Launcher", (part) -> addLauncher(context, settings, part));
        Container container = GameSetup.findContainer(context);
        if (container != null) add(report, "Windows settings", (part) -> addContainer(container, part));

        List<File> sessions = SessionLog.getFiles(context);
        for (int i = 0; i < sessions.size(); i++) {
            File session = sessions.get(i);
            add(report, i == 0 ? "Last session" : "Earlier session " + i, (part) -> addSession(session, part));
        }
        if (container != null) {
            add(report, "What kept the game busy", (part) -> addMeasured(container, part));
            add(report, "BFME2 Accelerator", (part) -> addAddon(container, part));
        }
        add(report, "Last installation", (part) -> part.file(UnpackService.getLogFile(), LONGEST_FILE));
        if (container != null) add(report, "Last update", (part) -> addUpdate(container, part));
        add(report, "Logs of the game and its launcher", (part) -> addGameLogs(settings, container, part));
        if (Build.VERSION.SDK_INT >= 30) add(report, "How this app ended before", (part) -> addEnds(context, part));
        add(report, "Android's log for this app", LogExport::addAndroidLog);

        File file = new File(LogView.getLogFile().getParentFile(),
                             "aotr-log-" + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ENGLISH).format(now) + ".txt");
        Files.write(file.toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
        return file;
    }

    /** Lets the player choose where the file goes. False if this device has no app that could take it. */
    static boolean share(Activity activity, File file) {
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".FileProvider", file);
        Intent send = new Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.getName())
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // The share screen needs this to pass the permission on
        send.setClipData(ClipData.newRawUri(null, uri));
        if (send.resolveActivity(activity.getPackageManager()) == null) return false;
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.launcher_export)));
        return true;
    }

    static String getVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        }
        catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** A part that fails doesn't keep the others from being exported. */
    private static void add(LogReport report, String title, Part part) {
        report.section(title);
        try {
            part.add(report);
        }
        catch (Exception e) {
            report.line("(not available: " + e + ")");
        }
    }

    private static void addDevice(Context context, LogReport report) {
        report.line("Model", Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")");
        report.line("Android", Build.VERSION.RELEASE + ", " + Build.DISPLAY);
        StringBuilder speeds = new StringBuilder(), allowed = new StringBuilder();
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) {
            speeds.append(' ').append(CPUStatus.getMaxClockSpeed(i));
            allowed.append(' ').append(SpeedWatch.readClock(i, "scaling_max_freq"));
        }
        report.line("Processor", (Build.VERSION.SDK_INT >= 31 ? Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL : Build.HARDWARE) + ", cores up to" + speeds + " MHz, now allowed" + allowed);
        // What Winlator noted down before the first start. Asking the driver again can crash, and that must not happen here
        SharedPreferences winlator = PreferenceManager.getDefaultSharedPreferences(context);
        report.line("Graphics", winlator.getString("gpu_renderer", "not known before the first start") + ", " + winlator.getString("gpu_version", ""));

        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        context.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        report.line("Memory", Formatter.formatShortFileSize(context, memory.availMem) + " free of " + Formatter.formatShortFileSize(context, memory.totalMem));
        for (File place : Storage.getPlaces(context)) {
            report.line("Storage", place + ", " + Formatter.formatShortFileSize(context, place.getUsableSpace())
                                   + " free of " + Formatter.formatShortFileSize(context, place.getTotalSpace()));
        }
        for (Display display : context.getSystemService(DisplayManager.class).getDisplays()) {
            Display.Mode mode = display.getMode();
            report.line("Screen", String.format(Locale.ENGLISH, "%s, %d x %d at %.0f Hz", display.getName(),
                                                mode.getPhysicalWidth(), mode.getPhysicalHeight(), mode.getRefreshRate()));
        }
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device == null || (device.getSources() & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD) continue;
            report.line("Controller", String.format(Locale.ENGLISH, "%s (%04x:%04x)", device.getName(), device.getVendorId(), device.getProductId()));
        }
        BatteryManager battery = context.getSystemService(BatteryManager.class);
        report.line("Battery", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%" + (battery.isCharging() ? ", charging" : ""));
    }

    private static void addLauncher(Context context, LauncherSettings settings, LogReport report) {
        File folder = settings.getGameFolder();
        report.line("Game folder", folder == null ? "none" : folder + ", " + GameFolder.inspect(folder).status);
        if (folder != null) {
            // Which version the parts are from that the mod's launcher replaces
            for (String name : PROGRAMS) {
                File file = new File(folder, name);
                report.line(name, file.isFile() ? file.length() + " bytes, " + new Date(file.lastModified()) : "not there");
            }
            String engines = InstallPlan.APP_DATA + "/" + EngineBuild.FOLDER;
            list(new File(folder, engines), engines + "/", 2, report);
        }
        for (Map.Entry<String, Object> setting : settings.getAll().entrySet()) report.line(setting.getKey(), setting.getValue());
        Unpacking running = UnpackService.getCurrent();
        if (running != null) report.line("An installation is on the screen or running:").line(running.describe());
        report.line("Winlator's settings", new TreeMap<>(PreferenceManager.getDefaultSharedPreferences(context).getAll()));
    }

    private static void addContainer(Container container, LogReport report) throws Exception {
        report.line("Version of the mod", GameRegistry.readVersion(new File(container.getRootDir(), ".wine/system.reg")));
        report.line("The game's detail", GameSetup.describeDetail(container));
        report.line(new JSONObject(FileUtils.readString(container.getConfigFile())).toString(1).replace("\\/", "/"));
        File[] shortcuts = new File(container.getUserDir(), "Desktop").listFiles((folder, name) -> name.endsWith(".desktop"));
        if (shortcuts != null) for (File shortcut : shortcuts) report.line("--- " + shortcut.getName()).file(shortcut, LONGEST_FILE);
    }

    /** What the mod's launcher reported when it ran last, see UpdateScript. */
    private static void addUpdate(Container container, LogReport report) {
        File folder = GameSetup.getScriptFolder(container);
        File script = new File(folder, UpdateScript.SCRIPT);
        if (!script.isFile()) {
            report.line("(none)");
            return;
        }
        report.line("Started", new Date(script.lastModified()));
        for (String name : new String[]{UpdateScript.RESULT, UpdateScript.LOG}) addFile(new File(folder, name), LONGEST_FILE, report);
    }

    private static void addSession(File session, LogReport report) {
        report.line(CappedLog.read(session));
        String speed = CappedLog.read(SessionLog.getSpeedFile(session));
        if (speed != null && !speed.isEmpty()) report.line("--- The game second by second: time, " + SpeedLog.COLUMNS).line(speed);
    }

    /** From the last time that the player had the game measured, see measure.c. */
    private static void addMeasured(Container container, LogReport report) {
        File file = new File(GameSetup.getHelperFolder(container), HelperCommand.MEASURED);
        if (file.isFile()) report.line("Until", new Date(file.lastModified())).file(file, LONGEST_MEASUREMENT);
        else report.line("(not measured)");
    }

    /** What our own Windows program did last, and the add-on's log from the last time that it was on. */
    private static void addAddon(Container container, LogReport report) {
        File folder = GameSetup.getHelperFolder(container);
        addFile(new File(folder, HelperCommand.NOTES), LONGEST_FILE, report);
        addFile(new File(folder, HelperCommand.ADDON_LOG), LONGEST_ADDON_LOG, report);
    }

    private static void addFile(File file, int most, LogReport report) {
        if (file.isFile()) report.line("--- " + file.getName() + ", " + new Date(file.lastModified())).file(file, most);
        else report.line("--- " + file.getName() + ": not there");
    }

    private static void addGameLogs(LauncherSettings settings, Container container, LogReport report) {
        List<File> logs = new ArrayList<>();
        long since = System.currentTimeMillis() - OLDEST_LOG_MS;
        if (container != null) {
            File data = GameSetup.getAppDataFolder(container);
            list(new File(data, "Launcher Files"), "Launcher Files/", 2, report);
            logs.addAll(LogReport.findLogs(data, 5, since));
        }
        File game = settings.getGameFolder();
        if (game != null) {
            logs.addAll(LogReport.findLogs(game, 0, since));
            for (String part : new String[]{"rotwk", "aotr"}) logs.addAll(LogReport.findLogs(new File(game, part), 0, since));
        }
        if (logs.isEmpty()) report.line("(none found)");
        for (File log : logs.subList(0, Math.min(MOST_FILES, logs.size()))) {
            report.line("--- " + log + ", " + new Date(log.lastModified())).file(log, LONGEST_FILE);
        }
    }

    private static void list(File folder, String path, int depth, LogReport report) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : Arrays.asList(files).subList(0, Math.min(MOST_LISTED, files.length))) {
            report.line(path + file.getName() + (file.isDirectory() ? "/" : ", " + file.length() + " bytes"));
            if (file.isDirectory() && depth > 0) list(file, path + file.getName() + "/", depth - 1, report);
        }
    }

    private static void addEnds(Context context, LogReport report) {
        if (Build.VERSION.SDK_INT < 30) return;
        for (ApplicationExitInfo end : context.getSystemService(ActivityManager.class).getHistoricalProcessExitReasons(null, 0, 10)) {
            report.line(new Date(end.getTimestamp()) + ": " + end);
        }
    }

    /** An app only gets to see its own lines. */
    private static void addAndroidLog(LogReport report) throws IOException {
        Process process = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "10000").redirectErrorStream(true).start();
        try (InputStream in = process.getInputStream()) {
            String text = LogReport.withoutRepeats(new String(StreamUtils.copyToByteArray(in), StandardCharsets.UTF_8));
            report.line(text.substring(Math.max(0, text.length() - LONGEST_ANDROID_LOG)));
        }
    }
}
