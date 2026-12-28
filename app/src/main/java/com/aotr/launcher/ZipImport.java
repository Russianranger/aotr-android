package com.aotr.launcher;

import android.os.Environment;
import android.text.format.Formatter;
import android.util.Log;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameZip;
import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.DownloadProgressDialog;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;

/** Unpacks a ZIP of the game or its installer into shared storage. Starting it again carries on where it stopped. */
final class ZipImport {
    private static final String TAG = "AotrZipImport";
    /** Only needed until the game is installed. */
    static final File INSTALLER_FOLDER = new File(Environment.getExternalStorageDirectory(), "AotR installer");
    private static final File GAME_FOLDER = new File(Environment.getExternalStorageDirectory(), "Age of the Ring");
    /** Left free after unpacking, for saved games and the system itself. */
    private static final long SPACE_TO_SPARE = 1L << 30;

    private final AppCompatActivity activity;
    private final File file;
    private final Callback<File> onImported;

    ZipImport(AppCompatActivity activity, File file, Callback<File> onImported) {
        this.activity = activity;
        this.file = file;
        this.onImported = onImported;
    }

    /** Looks inside first, then asks before unpacking. */
    void start() {
        Executors.newSingleThreadExecutor().execute(() -> {
            GameZip zip = null;
            try (ZipFile opened = GameZip.open(file)) {
                zip = GameZip.inspect(opened);
            }
            catch (IOException | RuntimeException e) {
                Log.w(TAG, "Couldn't read " + file, e);
            }
            GameZip result = zip;
            activity.runOnUiThread(() -> confirm(result));
        });
    }

    private void confirm(GameZip zip) {
        if (activity.isFinishing()) return;
        if (zip == null || zip.kind == GameZip.Kind.OTHER) {
            Messages.show(activity, R.string.launcher_zip_not_game_title, activity.getString(R.string.launcher_zip_not_game, file.getName()));
            return;
        }

        boolean installer = zip.kind == GameZip.Kind.INSTALLER;
        File target = installer ? INSTALLER_FOLDER : GAME_FOLDER;
        long free = Environment.getExternalStorageDirectory().getUsableSpace();
        String text = activity.getString(installer ? R.string.launcher_import_installer : R.string.launcher_import_confirm,
                                         size(zip.unpackedSize), target.getPath(), size(free));
        if (free < zip.unpackedSize + SPACE_TO_SPARE) text += "\n\n" + activity.getString(R.string.launcher_import_low_space);
        new AlertDialog.Builder(activity)
            .setTitle(installer ? R.string.launcher_import_installer_title : R.string.launcher_import_title)
            .setMessage(text)
            .setPositiveButton(R.string.launcher_import_start, (dialog, which) -> extract(zip, target))
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private void extract(GameZip zip, File target) {
        AppUtils.keepScreenOn(activity);
        AtomicBoolean stopped = new AtomicBoolean();
        DownloadProgressDialog progress = new DownloadProgressDialog(activity);
        progress.show(zip.kind == GameZip.Kind.INSTALLER ? R.string.launcher_importing_installer : R.string.launcher_importing,
                      () -> stopped.set(true));

        Executors.newSingleThreadExecutor().execute(() -> {
            String error = null;
            int[] shown = {0};
            try (ZipFile opened = GameZip.open(file)) {
                GameFolder.forgetUnfinished(target);
                zip.extract(opened, target, (done, total) -> {
                    int percent = total == 0 ? 100 : (int)(done * 100 / total);
                    if (percent != shown[0]) {
                        shown[0] = percent;
                        activity.runOnUiThread(() -> progress.setProgress(percent));
                    }
                    return !stopped.get();
                });
            }
            catch (InterruptedIOException e) {
                error = activity.getString(R.string.launcher_import_stopped);
            }
            catch (IOException | RuntimeException e) {
                Log.w(TAG, "Couldn't unpack " + file, e);
                error = activity.getString(R.string.launcher_import_failed, e.getMessage());
            }

            String problem = error;
            activity.runOnUiThread(() -> {
                progress.close();
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (problem == null) onImported.call(target);
                else Messages.show(activity, R.string.launcher_import_incomplete_title, problem);
            });
        });
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(activity, bytes);
    }
}
