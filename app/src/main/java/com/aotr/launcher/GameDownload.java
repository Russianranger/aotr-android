package com.aotr.launcher;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import java.io.File;

/**
 * Downloads a ZIP with Android's own download service. It carries on in the background, survives a
 * restart, and picks up again after a lost connection if the server allows that.
 */
final class GameDownload {
    enum State { NONE, RUNNING, WAITING, DONE, FAILED }

    private static final String FILE_NAME = "aotr-download.zip";

    private final DownloadManager manager;
    private final LauncherSettings settings;
    private final String title;

    State state = State.NONE;
    long bytes;
    /** -1 while the server hasn't said how large the file is. */
    long total;
    /** The finished file, once the state is DONE. */
    File file;
    /** Android's code for what went wrong, once the state is FAILED: an HTTP status, or 1000 and up. */
    int error;

    GameDownload(Context context, LauncherSettings settings, String title) {
        manager = (DownloadManager)context.getSystemService(Context.DOWNLOAD_SERVICE);
        this.settings = settings;
        this.title = title;
        refresh();
    }

    static boolean isUsable(String link) {
        Uri uri = Uri.parse(link);
        return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
            && uri.getHost() != null && !uri.getHost().isEmpty();
    }

    void start(String link) {
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(link))
            .setTitle(title)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, FILE_NAME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        settings.setDownload(manager.enqueue(request));
        refresh();
    }

    /** Stops the download, or forgets a finished one, and deletes its file. */
    void remove() {
        manager.remove(settings.getDownload());
        settings.setDownload(LauncherSettings.NO_DOWNLOAD);
        refresh();
    }

    void refresh() {
        state = State.NONE;
        file = null;
        long id = settings.getDownload();
        if (id == LauncherSettings.NO_DOWNLOAD) return;

        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) return;
            bytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));

            switch (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                case DownloadManager.STATUS_SUCCESSFUL: {
                    String location = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                    if (location != null) file = new File(Uri.parse(location).getPath());
                    state = file != null && file.isFile() ? State.DONE : State.NONE;
                    break;
                }
                case DownloadManager.STATUS_FAILED:
                    state = State.FAILED;
                    error = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    break;
                case DownloadManager.STATUS_RUNNING:
                    state = State.RUNNING;
                    break;
                default:
                    state = State.WAITING;
                    break;
            }
        }
    }

    boolean isActive() {
        return state == State.RUNNING || state == State.WAITING;
    }
}
