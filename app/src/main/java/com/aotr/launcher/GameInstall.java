package com.aotr.launcher;

import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.GameDrive;
import com.aotr.launcher.core.GameFinder;
import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameInstaller;
import com.aotr.launcher.core.InstallResult;
import com.aotr.launcher.core.InstallScript;
import com.winlator.R;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.PreloaderDialog;
import com.winlator.widget.LogView;
import com.winlator.xenvironment.RootFSInstaller;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Installs the game with the mod team's own Windows installer. That runs in a Windows session, like
 * the game does. The app restarts when the session ends, so the result is picked up after that.
 */
final class GameInstall {
    private static final String FOLDER = "Age of the Ring";
    private static final String KEPT_LOG = "install-log.txt";
    /** The installer doesn't say beforehand how much space the game takes. This is a cautious guess. */
    private static final int SPACE_FACTOR = 2;

    private final AppCompatActivity activity;
    private final LauncherSettings settings;

    GameInstall(AppCompatActivity activity, LauncherSettings settings) {
        this.activity = activity;
        this.settings = settings;
    }

    /** Checks the installer, asks where the game should go, and starts installing. */
    void start(File program) {
        Executors.newSingleThreadExecutor().execute(() -> {
            GameInstaller installer = new GameInstaller(program);
            List<File> places = new ArrayList<>();
            for (File place : Storage.getPlaces(activity)) if (Storage.canWrite(place)) places.add(place);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                if (!installer.badParts.isEmpty()) {
                    Messages.show(activity, R.string.launcher_install_incomplete_title,
                                  activity.getString(R.string.launcher_install_incomplete, TextUtils.join("\n", installer.badParts)));
                }
                else if (places.isEmpty() || !GameDrive.canHold(program.getParentFile())) {
                    Messages.show(activity, R.string.launcher_folder_problem_title,
                                  activity.getText(places.isEmpty() ? R.string.launcher_storage : R.string.launcher_status_bad_path));
                }
                else confirm(installer, places);
            });
        });
    }

    private void confirm(GameInstaller installer, List<File> places) {
        long needed = installer.size * SPACE_FACTOR;
        View content = activity.getLayoutInflater().inflate(R.layout.launcher_install, null);
        ((TextView)content.findViewById(R.id.launcher_install_text)).setText(
            activity.getString(R.string.launcher_install_confirm, installer.program.getName(), size(installer.size), size(needed)));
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
            if (places.get(best).getUsableSpace() < needed && place.getUsableSpace() > places.get(best).getUsableSpace()) best = i;
        }
        choices.setOnCheckedChangeListener((group, id) -> {
            File place = places.get(id - 1);
            File target = chooseFolder(place);
            boolean unfinished = GameFolder.isUnfinished(target.listFiles());
            String text = activity.getString(unfinished ? R.string.launcher_install_replace : R.string.launcher_install_target, target.getPath());
            if (place.getUsableSpace() < needed) text += "\n\n" + activity.getString(R.string.launcher_install_low_space);
            note.setText(text);
        });
        choices.check(best + 1);

        new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_install_title)
            .setView(content)
            .setPositiveButton(R.string.launcher_install_start, (dialog, which) ->
                prepare(installer.program, chooseFolder(places.get(choices.getCheckedRadioButtonId() - 1))))
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    /** A folder that isn't there yet, or one that an unfinished installation left behind. */
    private static File chooseFolder(File place) {
        for (int number = 1; ; number++) {
            File folder = new File(place, number == 1 ? FOLDER : FOLDER + " " + number);
            File[] files = folder.listFiles();
            if (!folder.exists() || files != null && (files.length == 0 || GameFolder.isUnfinished(files))) return folder;
        }
    }

    private void prepare(File program, File target) {
        RootFSInstaller.installIfNeeded(activity, (installed) -> {
            // Winlator already shows a message if it couldn't install
            if (!installed || activity.isFinishing()) return;
            PreloaderDialog progress = new PreloaderDialog(activity);
            progress.show(R.string.launcher_install_preparing);
            Executors.newSingleThreadExecutor().execute(() -> {
                FileUtils.delete(target);
                activity.runOnUiThread(() -> new GameSetup(activity, settings).prepareInstall(program, target, (intent) -> {
                    progress.close();
                    if (intent == null) {
                        Messages.show(activity, R.string.launcher_setup_failed_title, activity.getText(R.string.launcher_setup_failed));
                        return;
                    }
                    settings.setInstallation(program, target);
                    activity.startActivity(intent);
                }));
            });
        });
    }

    /** Picks up the result if the installer has just run. Hands over the game's folder if it worked. */
    void finish(Callback<File> onInstalled) {
        File program = settings.getInstaller();
        File target = settings.getInstallTarget();
        if (program == null || target == null) return;
        settings.setInstallation(null, null);

        Executors.newSingleThreadExecutor().execute(() -> {
            File results = GameSetup.findInstallFolder(activity);
            InstallResult result = InstallResult.read(FileUtils.read(new File(results, InstallScript.RESULT)),
                                                      FileUtils.read(new File(results, InstallScript.LOG)));
            FileUtils.copy(new File(results, InstallScript.LOG), new File(LogView.getLogFile().getParentFile(), KEPT_LOG));

            // The installer should use the folder it was given, but drive C is worth a look too
            File found = result.succeeded ? GameFinder.find(Arrays.asList(target, results.getParentFile())) : null;
            File game = found != null && GameFolder.inspect(found).isReady() ? found : null;
            // With its registry values next to it, this copy also works after the app was reinstalled
            if (game != null) FileUtils.copy(new File(results, InstallScript.REGISTRY), new File(game, GameSetup.REGISTRY_EXPORT));

            long size = new GameInstaller(program).size;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                if (game != null) {
                    onInstalled.call(game);
                    showSuccess(game, program.getParentFile(), size);
                }
                else showFailure(program, target, result);
            });
        });
    }

    private void showSuccess(File game, File installerFolder, long size) {
        AlertDialog.Builder message = new AlertDialog.Builder(activity).setTitle(R.string.launcher_install_done_title);
        if (installerFolder.equals(ZipImport.INSTALLER_FOLDER)) {
            // The launcher unpacked these files itself, so it can clean them up too
            message.setMessage(activity.getString(R.string.launcher_install_done_clean, game.getPath(), size(size)))
                .setPositiveButton(R.string.launcher_delete, (dialog, which) -> delete(installerFolder))
                .setNegativeButton(R.string.launcher_keep, null);
        }
        else message.setMessage(activity.getString(R.string.launcher_install_done, game.getPath(), installerFolder.getPath(), size(size)))
                .setPositiveButton(android.R.string.ok, null);
        message.show();
    }

    private void showFailure(File program, File target, InstallResult result) {
        String text = result.succeeded ? activity.getString(R.string.launcher_install_not_there, target.getPath())
                    : result.problem == null ? activity.getString(R.string.launcher_install_closed)
                    : activity.getString(R.string.launcher_install_problem, result.problem);
        new AlertDialog.Builder(activity)
            .setTitle(R.string.launcher_install_failed_title)
            .setMessage(text)
            .setPositiveButton(R.string.launcher_install_again, (dialog, which) -> start(program))
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void delete(File folder) {
        PreloaderDialog progress = new PreloaderDialog(activity);
        progress.show(R.string.launcher_deleting);
        Executors.newSingleThreadExecutor().execute(() -> {
            FileUtils.delete(folder);
            progress.closeOnUiThread();
        });
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(activity, bytes);
    }
}
