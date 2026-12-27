package com.aotr.launcher;

import android.app.Activity;

import androidx.appcompat.app.AlertDialog;

/** Short messages the player has to read before going on. */
final class Messages {
    private Messages() {}

    static void show(Activity activity, int title, CharSequence text) {
        if (activity.isFinishing()) return;
        new AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }
}
