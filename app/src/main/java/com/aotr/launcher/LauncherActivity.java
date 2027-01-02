package com.aotr.launcher;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.GameDrive;
import com.aotr.launcher.core.GameFinder;
import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameInstaller;
import com.aotr.launcher.core.UpdateResult;
import com.aotr.launcher.core.UpdateScript;
import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.PreloaderDialog;
import com.winlator.xenvironment.RootFSInstaller;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/** The launcher's only screen: get the game, choose how to play, and start it. */
public final class LauncherActivity extends AppCompatActivity {
    private static final int REQUEST_STORAGE = 1;
    private static final long DOWNLOAD_REFRESH_MS = 1000;
    /** Where the mod team offers the whole game. */
    private static final String WEBSITE = "https://ageofthering.net";
    /** Below this part of the possible speed, in percent, the processor is held back enough to notice it in the game. */
    private static final int HELD_BACK = 95;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final Runnable refreshDownload = this::refreshDownload;
    private LauncherSettings settings;
    private GameDownload download;
    private GameInstall installation;
    /** The result of the last check, or null while no folder is chosen. */
    private GameFolder game;
    private Runnable onStorageAllowed;
    private boolean isExporting;

    private TextView statusView;
    private TextView folderView;
    private TextView powerView;
    private Button playButton;
    private Button exportButton;
    private Button downloadRow;
    private Button updateRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.launcher_activity);
        AppUtils.hideSystemUI(this);
        settings = new LauncherSettings(this);
        download = new GameDownload(this, settings, getString(R.string.launcher_download_title));
        installation = new GameInstall(this, settings, this::useFolder);

        statusView = findViewById(R.id.launcher_status);
        folderView = findViewById(R.id.launcher_folder);
        powerView = findViewById(R.id.launcher_power);
        playButton = findViewById(R.id.launcher_play);
        playButton.setOnClickListener((view) -> withStorage(isReady() ? this::play : isInstalled() ? this::askToUpdate : this::findGame));
        playButton.requestFocus();
        exportButton = findViewById(R.id.launcher_export);
        exportButton.setOnClickListener((view) -> withStorage(this::exportLogs));
        ((TextView)findViewById(R.id.launcher_version)).setText(LogExport.getVersion(this));

        bindSwitch(R.id.launcher_offline, R.string.launcher_offline, R.string.launcher_offline_hint,
                   settings.isOffline(), (view, on) -> settings.setOffline(on));
        bindSwitch(R.id.launcher_fps, R.string.launcher_fps, R.string.launcher_fps_hint,
                   settings.isShowFps(), (view, on) -> settings.setShowFps(on));
        bindSwitch(R.id.launcher_second_screen, R.string.launcher_second_screen, R.string.launcher_second_screen_hint,
                   settings.isSecondScreen(), (view, on) -> settings.setSecondScreen(on));
        bindSwitch(R.id.launcher_accelerator, R.string.launcher_accelerator, R.string.launcher_accelerator_hint,
                   settings.isAccelerated(), (view, on) -> settings.setAccelerated(on));
        bindSwitch(R.id.launcher_measure, R.string.launcher_measure, R.string.launcher_measure_hint,
                   settings.isMeasuring(), (view, on) -> settings.setMeasuring(on));

        bindRow(R.id.launcher_choose, R.string.launcher_choose, R.string.launcher_choose_hint,
                () -> withStorage(() -> new FileBrowser(this, FileBrowser.Goal.FOLDER, this::useFolder).show()));
        bindRow(R.id.launcher_import, R.string.launcher_import, R.string.launcher_import_hint,
                () -> withStorage(() -> new FileBrowser(this, FileBrowser.Goal.ZIP, this::importZip).show()));
        downloadRow = bindRow(R.id.launcher_download, R.string.launcher_download, R.string.launcher_download_hint,
                () -> withStorage(this::onDownloadRow));
        updateRow = bindRow(R.id.launcher_update, R.string.launcher_update, R.string.launcher_update_hint,
                () -> withStorage(this::askToUpdate));
        bindRow(R.id.launcher_controls, R.string.launcher_controls, R.string.launcher_controls_hint,
                () -> Messages.show(this, R.string.launcher_controls, getText(R.string.launcher_controls_list)));
        bindRow(R.id.launcher_advanced, R.string.launcher_advanced, R.string.launcher_advanced_hint,
                () -> startActivity(new Intent(this, MainActivity.class)));

        showGame(null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        findViewById(R.id.launcher_second_screen).setVisibility(SecondScreen.find(this) != null ? View.VISIBLE : View.GONE);
        refreshDownload();
        installation.resume();
        if (settings.isUpdating()) finishUpdate();

        background.execute(() -> {
            int[] limit = SpeedWatch.readLimit();
            runOnUiThread(() -> showPower(limit));
        });
        File folder = settings.getGameFolder();
        if (folder != null) background.execute(() -> {
            GameFolder found = GameFolder.complete(folder);
            runOnUiThread(() -> showGame(found));
        });
    }

    /** The game does nearly everything on one core, so the speed of the fastest one counts. */
    private void showPower(int[] limit) {
        boolean isHeldBack = limit != null && limit[0] * 100 < limit[1] * HELD_BACK;
        powerView.setVisibility(isHeldBack ? View.VISIBLE : View.GONE);
        if (isHeldBack) powerView.setText(getString(R.string.launcher_power, limit[0] / 1000f, limit[1] / 1000f));
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshDownload);
        installation.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        background.shutdown();
        super.onDestroy();
    }

    // Playing and updating

    private boolean isReady() {
        return game != null && game.isReady();
    }

    private boolean isInstalled() {
        return game != null && game.isInstalled();
    }

    private void play() {
        start(new GameSetup(this, settings)::prepare);
    }

    /** Opens the mod's own launcher, to get a newer version or an engine that is missing. */
    private void askToUpdate() {
        String text = getString(isReady() ? R.string.launcher_update_confirm : R.string.launcher_engine_confirm)
                    + "\n\n" + getString(R.string.launcher_update_advice);
        if (settings.isOffline()) text += "\n\n" + getString(R.string.launcher_update_offline);
        new AlertDialog.Builder(this)
            .setTitle(isReady() ? R.string.launcher_update_title : R.string.launcher_engine_title)
            .setMessage(text)
            .setPositiveButton(R.string.launcher_update_start, (dialog, which) -> {
                ((CompoundButton)findViewById(R.id.launcher_offline)).setChecked(false);
                start(new GameSetup(this, settings)::prepareUpdate);
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    /** Speaks up if the mod's launcher crashed. The app restarts when a session ends, so this comes after that. */
    private void finishUpdate() {
        settings.setUpdating(false);
        background.execute(() -> {
            File results = GameSetup.findScriptFolder(this);
            UpdateResult result = UpdateResult.read(FileUtils.read(new File(results, UpdateScript.RESULT)),
                                                    FileUtils.read(new File(results, UpdateScript.LOG)));
            // A copy without an engine comes from a newer version already
            boolean isReady = GameFolder.inspect(settings.getGameFolder()).isReady();
            int otherWay = isReady ? R.string.launcher_update_other_way : R.string.launcher_engine_other_way;
            if (result.crashed) runOnUiThread(() -> showUpdateFailure(result, getString(otherWay)));
        });
    }

    private void showUpdateFailure(UpdateResult result, String otherWay) {
        if (isFinishing()) return;
        AlertDialog.Builder message = new AlertDialog.Builder(this).setNegativeButton(R.string.launcher_close, null);
        if (result.isTooOld) {
            message.setTitle(R.string.launcher_update_too_old_title)
                .setMessage(getString(R.string.launcher_update_too_old) + "\n\n" + otherWay)
                .setPositiveButton(R.string.launcher_website, (dialog, which) -> openWebsite());
        }
        else {
            message.setTitle(R.string.launcher_update_failed_title)
                .setMessage((result.problem == null ? getString(R.string.launcher_update_crashed_silently)
                                                    : getString(R.string.launcher_update_crashed, result.problem)) + "\n\n" + otherWay)
                .setPositiveButton(R.string.launcher_export, (dialog, which) -> withStorage(this::exportLogs))
                .setNeutralButton(R.string.launcher_website, (dialog, which) -> openWebsite());
        }
        message.show().getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private void openWebsite() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE)));
        }
        catch (ActivityNotFoundException e) {
            Messages.show(this, R.string.launcher_website, WEBSITE);
        }
    }

    /** Starts a Windows session for the game's folder, once the given step has prepared it. */
    private void start(BiConsumer<File, Callback<Intent>> setup) {
        File root = game.root;
        RootFSInstaller.installIfNeeded(this, (installed) -> {
            // Winlator already shows a message if it couldn't install
            if (!installed || isFinishing()) return;
            PreloaderDialog progress = new PreloaderDialog(this);
            progress.show(R.string.launcher_preparing);
            setup.accept(root, (intent) -> {
                progress.close();
                if (intent != null) startActivity(intent);
                else Messages.show(this, R.string.launcher_setup_failed_title, getString(R.string.launcher_setup_failed));
            });
        });
    }

    // Getting the game

    private void showGame(GameFolder found) {
        game = found;
        statusView.setText(found == null ? R.string.launcher_status_none : describe(found.status));
        folderView.setText(isInstalled() ? found.root.getPath() : null);
        playButton.setText(isReady() ? R.string.launcher_play : isInstalled() ? R.string.launcher_get_engine : R.string.launcher_find);
        updateRow.setVisibility(isInstalled() && found.hasUpdater ? View.VISIBLE : View.GONE);
    }

    private static int describe(GameFolder.Status status) {
        switch (status) {
            case READY: return R.string.launcher_status_ready;
            case NEEDS_DOWNLOAD: return R.string.launcher_status_needs_download;
            case NOT_A_FOLDER: return R.string.launcher_status_unreadable;
            case ONLY_INSTALLER: return R.string.launcher_status_installer;
            case UNFINISHED: return R.string.launcher_status_unfinished;
            case MISSING_ENGINE: return R.string.launcher_status_missing_engine;
            case MISSING_MOD: return R.string.launcher_status_missing_mod;
            case MISSING_BASE_GAME: return R.string.launcher_status_missing_base_game;
            default: return R.string.launcher_status_not_found;
        }
    }

    /** Saves most players from looking for the folder themselves. */
    private void findGame() {
        playButton.setEnabled(false);
        statusView.setText(R.string.launcher_status_searching);
        List<File> places = Storage.getPlaces(this);
        background.execute(() -> {
            File found = GameFinder.find(places);
            runOnUiThread(() -> {
                playButton.setEnabled(true);
                playButton.requestFocus();
                showGame(game);
                if (found != null) useFolder(found);
                else Messages.show(this, R.string.launcher_find_none_title, getText(R.string.launcher_find_none));
            });
        });
    }

    private void useFolder(File picked) {
        background.execute(() -> {
            GameFolder found = GameFolder.complete(picked);
            runOnUiThread(() -> {
                if (found.isInstalled() && GameDrive.canHold(found.root)) {
                    settings.setGameFolder(found.root);
                    showGame(found);
                }
                else if (found.installer != null) {
                    if (GameInstaller.isZip(found.installer)) importZip(found.installer);
                    else installation.start(found.installer);
                }
                else {
                    int problem = found.isInstalled() ? R.string.launcher_status_bad_path : describe(found.status);
                    Messages.show(this, R.string.launcher_folder_problem_title, getText(problem));
                }
            });
        });
    }

    private void importZip(File zip) {
        new ZipImport(this, zip, (folder) -> {
            // Asked first, because installing from an unpacked installer needs the space
            if (zip.equals(download.file)) confirm(R.string.launcher_download_delete_title, R.string.launcher_download_delete,
                                                   R.string.launcher_delete, this::forgetDownload, () -> useFolder(folder));
            else useFolder(folder);
        }).start();
    }

    private void onDownloadRow() {
        download.refresh();
        switch (download.state) {
            case RUNNING:
            case WAITING:
                confirm(R.string.launcher_download_stop_title, R.string.launcher_download_stop, R.string.launcher_stop, this::forgetDownload, () -> {});
                break;
            case DONE:
                importZip(download.file);
                break;
            default:
                askForLink();
                break;
        }
    }

    private void askForLink() {
        View content = getLayoutInflater().inflate(R.layout.launcher_link, null);
        EditText linkView = content.findViewById(R.id.launcher_link);
        linkView.setText(getCopiedLink());
        new AlertDialog.Builder(this)
            .setTitle(R.string.launcher_download)
            .setView(content)
            .setPositiveButton(R.string.launcher_download_start, (dialog, which) -> {
                String link = linkView.getText().toString().trim();
                if (GameDownload.isUsable(link)) {
                    download.start(link);
                    refreshDownload();
                }
                else Messages.show(this, R.string.launcher_download, getText(R.string.launcher_download_bad_link));
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private String getCopiedLink() {
        ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData copied = clipboard.getPrimaryClip();
        if (copied == null || copied.getItemCount() == 0) return "";
        String text = copied.getItemAt(0).coerceToText(this).toString().trim();
        return GameDownload.isUsable(text) ? text : "";
    }

    private void forgetDownload() {
        download.remove();
        refreshDownload();
    }

    private void refreshDownload() {
        handler.removeCallbacks(refreshDownload);
        download.refresh();
        downloadRow.setText(rowText(R.string.launcher_download, describeDownload()));
        if (download.isActive()) handler.postDelayed(refreshDownload, DOWNLOAD_REFRESH_MS);
    }

    private String describeDownload() {
        String bytes = Formatter.formatShortFileSize(this, download.bytes);
        switch (download.state) {
            case RUNNING:
            case WAITING:
                if (download.state == GameDownload.State.WAITING) return getString(R.string.launcher_download_waiting, bytes);
                if (download.total <= 0) return getString(R.string.launcher_download_running_unknown, bytes);
                return getString(R.string.launcher_download_running, download.bytes * 100 / download.total, bytes,
                                 Formatter.formatShortFileSize(this, download.total));
            case DONE: return getString(R.string.launcher_download_done, bytes);
            case FAILED: return getString(R.string.launcher_download_failed, download.error);
            default: return getString(R.string.launcher_download_hint);
        }
    }

    // Logs

    private void exportLogs() {
        // Not disabled in the meantime, because then a controller would lose its place
        if (isExporting) return;
        isExporting = true;
        exportButton.setText(R.string.launcher_export_running);
        background.execute(() -> {
            File file = null;
            String problem = null;
            try {
                file = LogExport.write(this, settings);
            }
            catch (IOException e) {
                problem = e.getMessage();
            }
            File saved = file;
            String failure = problem;
            runOnUiThread(() -> showExport(saved, failure));
        });
    }

    private void showExport(File file, String problem) {
        isExporting = false;
        exportButton.setText(R.string.launcher_export);
        if (isFinishing()) return;
        if (file == null) Messages.show(this, R.string.launcher_export, getString(R.string.launcher_export_failed, problem));
        else if (LogExport.share(this, file)) Toast.makeText(this, R.string.launcher_export_saved, Toast.LENGTH_LONG).show();
        else Messages.show(this, R.string.launcher_export, getString(R.string.launcher_export_not_shared, file.getName()));
    }

    // Storage permission

    private void withStorage(Runnable action) {
        if (Storage.isAllowed(this)) {
            action.run();
            return;
        }
        onStorageAllowed = action;
        requestPermissions(Storage.PERMISSIONS, REQUEST_STORAGE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Runnable action = onStorageAllowed;
        onStorageAllowed = null;
        if (requestCode != REQUEST_STORAGE || action == null) return;
        if (Storage.isAllowed(this)) action.run();
        else Messages.show(this, R.string.launcher_storage_title, getText(R.string.launcher_storage));
    }

    // Views

    private void bindSwitch(int id, int title, int hint, boolean on, CompoundButton.OnCheckedChangeListener listener) {
        CompoundButton row = findViewById(id);
        row.setText(rowText(title, getText(hint)));
        row.setChecked(on);
        row.setOnCheckedChangeListener(listener);
    }

    private Button bindRow(int id, int title, int hint, Runnable action) {
        Button row = findViewById(id);
        row.setText(rowText(title, getText(hint)));
        row.setOnClickListener((view) -> action.run());
        return row;
    }

    /** A title with a smaller, dimmer line under it. */
    private CharSequence rowText(int title, CharSequence hint) {
        SpannableStringBuilder text = new SpannableStringBuilder(getText(title)).append('\n');
        int start = text.length();
        text.append(hint);
        text.setSpan(new RelativeSizeSpan(0.8f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(getColor(R.color.launcher_text_dim)), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** Runs the action if the player agrees, and the next step either way. */
    private void confirm(int title, int text, int button, Runnable action, Runnable next) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(button, (dialog, which) -> action.run())
            .setNegativeButton(R.string.cancel, null)
            .setOnDismissListener((dialog) -> next.run())
            .show();
    }
}
