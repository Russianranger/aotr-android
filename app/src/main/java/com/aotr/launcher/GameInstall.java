package com.aotr.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.GameDrive;
import com.aotr.launcher.core.GameFinder;
import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameInstaller;
import com.aotr.launcher.core.GameRegistry;
import com.aotr.launcher.core.InnoSetup;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.InstallResult;
import com.aotr.launcher.core.InstallScript;
import com.aotr.launcher.core.Unpacking;
import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.PreloaderDialog;
import com.winlator.xenvironment.RootFSInstaller;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Installs the game from the mod team's own Windows installer. Normally the app unpacks it, which takes
 * minutes. If that doesn't work, the installer can also run in a Windows session, like the game does.
 * That takes hours, and the app restarts when the session ends, so the result is picked up after that.
 */
final class GameInstall {
    private static final String TAG = "AotrInstall";
    private static final String FOLDER = "Age of the Ring";
    /** For an installer that can't be read here, and so doesn't tell how much space the game takes. A cautious guess. */
    private static final int SPACE_FACTOR = 2;
    /** Left free after installing, for saved games and the system itself. */
    private static final long SPACE_TO_SPARE = 1L << 30;
    /** Not more often, because Android's test tools can only read a screen that stays the same for a second. */
    private static final long REFRESH_MS = 2000;

    private final AppCompatActivity activity;
    private final LauncherSettings settings;
    private final Callback<File> onInstalled;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AlertDialog progress;

    /** Hands over the game's folder once it is installed. */
    GameInstall(AppCompatActivity activity, LauncherSettings settings, Callback<File> onInstalled) {
        this.activity = activity;
        this.settings = settings;
        this.onInstalled = onInstalled;
    }

    /** Checks the installer, asks where the game should go, and starts installing. */
    void start(File program) {
        start(program, false);
    }

    private void start(File program, boolean inWindows) {
        PreloaderDialog checking = new PreloaderDialog(activity);
        checking.show(R.string.launcher_install_checking);
        Executors.newSingleThreadExecutor().execute(() -> {
            GameInstaller installer = new GameInstaller(program);
            List<File> places = new ArrayList<>();
            for (File place : Storage.getPlaces(activity)) if (Storage.canWrite(place)) places.add(place);
            InnoSetup setup = installer.badParts.isEmpty() ? read(program) : null;
            InstallPlan plan = setup == null ? null : new InstallPlan(setup);
            boolean needsWindows = inWindows || plan == null || !plan.missing.isEmpty();
            activity.runOnUiThread(() -> {
                checking.close();
                if (activity.isFinishing()) return;
                if (!installer.badParts.isEmpty()) {
                    Messages.show(activity, R.string.launcher_install_incomplete_title,
                                  activity.getString(R.string.launcher_install_incomplete, TextUtils.join("\n", installer.badParts)));
                }
                else if (places.isEmpty() || !GameDrive.canHold(program.getParentFile())) {
                    Messages.show(activity, R.string.launcher_folder_problem_title,
                                  activity.getText(places.isEmpty() ? R.string.launcher_storage : R.string.launcher_status_bad_path));
                }
                else confirm(installer, setup, plan, needsWindows, places);
            });
        });
    }

    /** What is in the installer, or null if only Windows can tell. */
    private static InnoSetup read(File program) {
        try {
            return new InnoSetup(program);
        }
        catch (IOException | RuntimeException e) {
            Log.w(TAG, "Can't read " + program, e);
            return null;
        }
    }

    private void confirm(GameInstaller installer, InnoSetup setup, InstallPlan plan, boolean inWindows, List<File> places) {
        View content = activity.getLayoutInflater().inflate(R.layout.launcher_install, null);
        long roughSize = plan == null ? installer.size * SPACE_FACTOR : plan.size;
        ((TextView)content.findViewById(R.id.launcher_install_text)).setText(
            activity.getString(inWindows ? R.string.launcher_install_confirm_windows : R.string.launcher_install_confirm,
                               installer.program.getName(), size(installer.size), size(roughSize)));
        TextView note = content.findViewById(R.id.launcher_install_note);
        RadioGroup choices = content.findViewById(R.id.launcher_install_places);

        // The first place with enough space, or else the one with the most
        int best = 0;
        for (int i = 0; i < places.size(); i++) {
            File place = places.get(i);
            RadioButton choice = new RadioButton(activity);
            choice.setId(i + 1);
            choice.setText(Storage.describe(activity, place, i == 0));
            choices.addView(choice);
            if (!isEnough(places.get(best), plan, roughSize) && place.getUsableSpace() > places.get(best).getUsableSpace()) best = i;
        }
        choices.setOnCheckedChangeListener((group, id) -> {
            File place = places.get(id - 1);
            File target = chooseFolder(place);
            // What is there from an earlier attempt gets deleted first, so the space it takes up counts as free
            boolean unfinished = GameFolder.isUnfinished(target.listFiles());
            String text = activity.getString(unfinished ? R.string.launcher_install_replace : R.string.launcher_install_target, target.getPath());
            if (!unfinished && !isEnough(place, plan, roughSize)) text += "\n\n" + activity.getString(R.string.launcher_install_low_space);
            note.setText(text);
        });
        choices.check(best + 1);

        new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_install_title)
            .setView(content)
            .setPositiveButton(R.string.launcher_install_start, (dialog, which) -> {
                File target = chooseFolder(places.get(choices.getCheckedRadioButtonId() - 1));
                if (inWindows) startWindows(installer.program, target);
                else startUnpacking(new Unpacking(setup, plan, target));
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private static boolean isEnough(File place, InstallPlan plan, long roughSize) {
        // Memory cards hand out space in large blocks, which adds up with this many small files
        long needed = plan == null ? roughSize : plan.sizeInBlocks(Math.max(1, new StatFs(place.getPath()).getBlockSizeLong())) + SPACE_TO_SPARE;
        return place.getUsableSpace() >= needed;
    }

    /** A folder that isn't there yet, or one that an unfinished installation left behind. */
    private static File chooseFolder(File place) {
        for (int number = 1; ; number++) {
            File folder = new File(place, number == 1 ? FOLDER : FOLDER + " " + number);
            File[] files = folder.listFiles();
            if (!folder.exists() || files != null && (files.length == 0 || GameFolder.isUnfinished(files))) return folder;
        }
    }

    /** Shows how far the installation is, or picks up the result of one. For whenever the launcher appears. */
    void resume() {
        Unpacking unpacking = UnpackService.getCurrent();
        File program = settings.getInstaller();
        File target = settings.getInstallTarget();
        if (unpacking != null) showProgress(unpacking);
        else if (program != null && target != null) {
            boolean inWindows = settings.isInstallingInWindows();
            settings.forgetInstallation();
            if (inWindows) finishWindows(program, target);
            // Android closed the app in the meantime, or the device was turned off
            else showFailure(program, activity.getString(R.string.launcher_install_interrupted), false);
        }
    }

    /** The installation itself goes on. */
    void pause() {
        handler.removeCallbacksAndMessages(null);
        if (progress != null) progress.dismiss();
        progress = null;
    }

    // Unpacking the installer

    private void startUnpacking(Unpacking unpacking) {
        settings.setInstallation(unpacking.program, unpacking.target, false);
        UnpackService.start(activity, unpacking);
        showProgress(unpacking);
    }

    private void showProgress(Unpacking unpacking) {
        if (progress != null) return;
        AppUtils.keepScreenOn(activity);
        View content = activity.getLayoutInflater().inflate(R.layout.launcher_progress, null);
        progress = new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_installing)
            .setView(content)
            .setCancelable(false)
            .setNegativeButton(R.string.launcher_stop, null)
            .show();
        // Set afterwards, because otherwise the button would also close this
        progress.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener((view) -> askToStop(unpacking));
        refresh(unpacking, content.findViewById(R.id.launcher_progress_bar), content.findViewById(R.id.launcher_progress_text));
    }

    private void refresh(Unpacking unpacking, ProgressBar bar, TextView text) {
        if (unpacking.getState() != Unpacking.State.RUNNING) {
            pause();
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            UnpackService.forget(activity);
            settings.forgetInstallation();
            finishUnpacking(unpacking);
            return;
        }
        bar.setIndeterminate(unpacking.getDone() == 0);
        bar.setProgress(unpacking.getPercent());
        text.setText(describeProgress(activity, unpacking));
        handler.postDelayed(() -> refresh(unpacking, bar, text), REFRESH_MS);
    }

    static String describeProgress(Context context, Unpacking unpacking) {
        if (unpacking.isDeleting()) return context.getString(R.string.launcher_install_deleting);
        if (unpacking.getDone() == 0) return context.getString(R.string.launcher_install_preparing);
        String done = Formatter.formatShortFileSize(context, unpacking.getDone());
        String all = Formatter.formatShortFileSize(context, unpacking.plan.size);
        long seconds = unpacking.getSecondsLeft();
        if (seconds < 0) return context.getString(R.string.launcher_installing_text, unpacking.getPercent(), done, all);
        if (seconds < 60) return context.getString(R.string.launcher_installing_text_end, unpacking.getPercent(), done, all);
        return context.getString(R.string.launcher_installing_text_left, unpacking.getPercent(), done, all, (seconds + 59) / 60);
    }

    private void askToStop(Unpacking unpacking) {
        new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_install_stop_title)
            .setMessage(R.string.launcher_install_stop)
            .setPositiveButton(R.string.launcher_stop, (dialog, which) -> unpacking.stop())
            .setNegativeButton(R.string.launcher_install_go_on, null)
            .show()
            // So that pressing A twice doesn't stop it
            .getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private void finishUnpacking(Unpacking unpacking) {
        switch (unpacking.getState()) {
            case DONE:
                finishUnpacked(unpacking);
                break;
            case STOPPED:
                delete(unpacking.target);
                break;
            case NO_SPACE:
                showFailure(unpacking.program, activity.getString(R.string.launcher_install_no_space, size(unpacking.plan.size),
                                                                  size(unpacking.target.getParentFile().getUsableSpace())), false);
                break;
            default:
                showFailure(unpacking.program, activity.getString(R.string.launcher_install_problem, unpacking.getProblem()), true);
                break;
        }
    }

    private void finishUnpacked(Unpacking unpacking) {
        Executors.newSingleThreadExecutor().execute(() -> {
            GameFolder found = GameFolder.complete(unpacking.target);
            long size = new GameInstaller(unpacking.program).size;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                if (found.isInstalled()) {
                    onInstalled.call(unpacking.target);
                    showSuccess(found, unpacking.program.getParentFile(), size);
                }
                else showFailure(unpacking.program, activity.getString(R.string.launcher_install_not_there, unpacking.target.getPath()), true);
            });
        });
    }

    // Running the installer in Windows

    private void startWindows(File program, File target) {
        RootFSInstaller.installIfNeeded(activity, (installed) -> {
            // Winlator already shows a message if it couldn't install
            if (!installed || activity.isFinishing()) return;
            PreloaderDialog preparing = new PreloaderDialog(activity);
            preparing.show(R.string.launcher_install_preparing);
            Executors.newSingleThreadExecutor().execute(() -> {
                FileUtils.delete(target);
                createUnfinished(target);
                activity.runOnUiThread(() -> new GameSetup(activity, settings).prepareInstall(program, target, (intent) -> {
                    preparing.close();
                    if (intent == null) {
                        Messages.show(activity, R.string.launcher_setup_failed_title, activity.getText(R.string.launcher_setup_failed));
                        return;
                    }
                    settings.setInstallation(program, target, true);
                    activity.startActivity(intent);
                }));
            });
        });
    }

    private static void createUnfinished(File target) {
        try {
            GameFolder.createUnfinished(target);
        }
        catch (IOException e) {
            // The next step runs into the same problem, and says so
            Log.w(TAG, "Couldn't create " + target, e);
        }
    }

    private void finishWindows(File program, File target) {
        Executors.newSingleThreadExecutor().execute(() -> {
            File results = GameSetup.findScriptFolder(activity);
            InstallResult result = InstallResult.read(FileUtils.read(new File(results, InstallScript.RESULT)),
                                                      FileUtils.read(new File(results, InstallScript.LOG)));
            FileUtils.copy(new File(results, InstallScript.LOG), UnpackService.getLogFile());
            if (result.succeeded) GameFolder.forgetUnfinished(target);
            // An installation from before an update of the app, when there was no sign for this
            else if (target.isDirectory()) createUnfinished(target);

            // The installer should use the folder it was given, but drive C is worth a look too
            File found = result.succeeded ? GameFinder.find(Arrays.asList(target, results.getParentFile())) : null;
            boolean isInstalled = found != null && GameFolder.inspect(found).isInstalled();
            if (isInstalled) {
                // With its registry values next to it, this copy also works after the app was reinstalled
                FileUtils.copy(new File(results, InstallScript.REGISTRY), new File(found, GameRegistry.EXPORT));
                GameSetup.moveSettings(activity, found);
            }
            GameFolder game = isInstalled ? GameFolder.complete(found) : null;

            long size = new GameInstaller(program).size;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                if (isInstalled) {
                    onInstalled.call(found);
                    showSuccess(game, program.getParentFile(), size);
                    return;
                }
                showFailure(program, result.succeeded ? activity.getString(R.string.launcher_install_not_there, target.getPath())
                                   : result.problem == null ? activity.getString(R.string.launcher_install_closed)
                                   : activity.getString(R.string.launcher_install_problem, result.problem), false);
            });
        });
    }

    // The result

    private void showSuccess(GameFolder game, File installerFolder, long size) {
        AlertDialog.Builder message = new AlertDialog.Builder(activity)
            .setTitle(game.isReady() ? R.string.launcher_install_done_title : R.string.launcher_install_almost_title);
        String text = activity.getString(R.string.launcher_install_done, game.root.getPath()) + "\n\n";
        if (!game.isReady()) text += activity.getString(R.string.launcher_install_almost) + "\n\n";
        if (installerFolder.equals(ZipImport.INSTALLER_FOLDER)) {
            // The launcher unpacked these files itself, so it can clean them up too
            message.setMessage(text + activity.getString(R.string.launcher_install_clean, size(size)))
                .setPositiveButton(R.string.launcher_delete, (dialog, which) -> delete(installerFolder))
                .setNegativeButton(R.string.launcher_keep, null);
        }
        else message.setMessage(text + activity.getString(R.string.launcher_install_clean_yourself, installerFolder.getPath(), size(size)))
                .setPositiveButton(android.R.string.ok, null);
        message.show();
    }

    private void showFailure(File program, String text, boolean offerWindows) {
        AlertDialog.Builder message = new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_install_failed_title)
            .setMessage(text)
            .setPositiveButton(R.string.launcher_install_again, (dialog, which) -> start(program))
            .setNegativeButton(R.string.cancel, null);
        if (offerWindows) message.setNeutralButton(R.string.launcher_install_windows, (dialog, which) -> start(program, true));
        message.show();
    }

    private void delete(File folder) {
        PreloaderDialog deleting = new PreloaderDialog(activity);
        deleting.show(R.string.launcher_deleting);
        Executors.newSingleThreadExecutor().execute(() -> {
            FileUtils.delete(folder);
            deleting.closeOnUiThread();
        });
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(activity, bytes);
    }
}
