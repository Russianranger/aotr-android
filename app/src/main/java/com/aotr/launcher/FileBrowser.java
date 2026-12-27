package com.aotr.launcher;

import android.app.Activity;
import android.content.DialogInterface;
import android.text.format.Formatter;
import android.view.KeyEvent;
import android.widget.ArrayAdapter;

import androidx.appcompat.app.AlertDialog;

import com.winlator.R;
import com.winlator.core.Callback;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Lets the player pick a folder or a ZIP. Unlike Android's own picker it works well with a
 * controller, opens every folder, and gives real paths, which Windows programs need.
 */
final class FileBrowser {
    enum Goal { FOLDER, ZIP }

    private final Activity activity;
    private final Goal goal;
    private final Callback<File> onPicked;
    private final List<File> places;
    private final List<File> files = new ArrayList<>();
    private final ArrayAdapter<String> rows;
    private AlertDialog dialog;
    /** Null while the list of places is shown: the device's storage and any SD cards. */
    private File folder;

    FileBrowser(Activity activity, Goal goal, Callback<File> onPicked) {
        this.activity = activity;
        this.goal = goal;
        this.onPicked = onPicked;
        places = Storage.getPlaces(activity);
        rows = new ArrayAdapter<>(activity, R.layout.launcher_browser_row);
    }

    void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
            .setTitle(" ")
            .setAdapter(rows, null)
            .setNegativeButton(R.string.cancel, null)
            .setOnKeyListener((dialog, keyCode, event) -> onKey(keyCode, event));
        if (goal == Goal.FOLDER) builder.setPositiveButton(R.string.launcher_browser_use_folder, (dialog, which) -> onPicked.call(folder));

        dialog = builder.create();
        // Set here instead of in the builder, which would close the dialog after every choice
        dialog.getListView().setOnItemClickListener((parent, view, position, id) -> open(files.get(position)));
        dialog.show();
        open(places.size() == 1 ? places.get(0) : null);
    }

    private void open(File target) {
        if (target != null && target.isFile()) {
            dialog.dismiss();
            onPicked.call(target);
            return;
        }

        folder = target;
        files.clear();
        rows.clear();
        if (folder == null) {
            for (File place : places) add(place, describePlace(place));
            dialog.setTitle(R.string.launcher_browser_places);
        }
        else {
            for (File file : list(folder)) add(file, describe(file));
            dialog.setTitle(folder.getPath());
        }
        if (goal == Goal.FOLDER) dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(folder != null);
        dialog.getListView().setSelection(0);
    }

    private void add(File file, String text) {
        files.add(file);
        rows.add(text);
    }

    /** Folders first, then ZIPs if one is wanted, each in alphabetical order. */
    private List<File> list(File parent) {
        List<File> folders = new ArrayList<>();
        List<File> zips = new ArrayList<>();
        File[] children = parent.listFiles();
        if (children != null) {
            Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File child : children) {
                if (child.getName().startsWith(".")) continue;
                if (child.isDirectory()) folders.add(child);
                else if (goal == Goal.ZIP && child.getName().toLowerCase(Locale.ENGLISH).endsWith(".zip")) zips.add(child);
            }
        }
        folders.addAll(zips);
        return folders;
    }

    private String describe(File file) {
        if (file.isDirectory()) return file.getName() + "/";
        return file.getName() + "  (" + Formatter.formatShortFileSize(activity, file.length()) + ")";
    }

    private String describePlace(File place) {
        boolean internal = place.equals(places.get(0));
        String name = activity.getString(internal ? R.string.launcher_browser_internal : R.string.launcher_browser_card);
        return name + "  (" + activity.getString(R.string.launcher_browser_free, Formatter.formatShortFileSize(activity, place.getUsableSpace())) + ")";
    }

    /** Back and B go up one folder, and close the browser from the top. */
    private boolean onKey(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_BUTTON_B) return false;
        if (event.getAction() != KeyEvent.ACTION_UP) return true;
        if (folder == null || places.size() == 1 && folder.equals(places.get(0))) dialog.dismiss();
        else open(places.contains(folder) ? null : folder.getParentFile());
        return true;
    }
}
