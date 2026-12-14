package com.imgedt.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.Settings;

/**
 * Android 12's "Media management" access: with it on, saving over a photo and
 * deleting one no longer ask every time. It is suggested once at each of the
 * moments it matters, and lives in Settings after that.
 */
public final class ManageMedia {

    public static final String FIRST_RUN = "manage_media_first_run";
    static final String FIRST_SAVE = "manage_media_offered";
    static final String FIRST_DELETE = "manage_media_first_delete";
    private static final String PREFS = "editor";

    private ManageMedia() {
    }

    /** True when this version of Android has the access at all. */
    public static boolean available() {
        return Build.VERSION.SDK_INT >= 31;
    }

    public static boolean isOn(Context context) {
        return Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(context);
    }

    /** Android's page where the person turns it on or off for this app. */
    public static Intent settingsIntent(Context context) {
        return new Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA,
                Uri.fromParts("package", context.getPackageName(), null));
    }

    /**
     * Suggests turning the access on, the first time for this {@code moment}.
     *
     * @param requestCode passed to startActivityForResult for Android's page, so the
     *                    activity can carry on when the person comes back
     * @param declined    runs when the person says no, or the page can't be opened
     * @return false, and nothing happens, when there is nothing to suggest
     */
    public static boolean offer(Activity activity, String moment, int requestCode, Runnable declined) {
        if (!available() || isOn(activity)) return false;
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        if (prefs.getBoolean(moment, false)) return false;
        prefs.edit().putBoolean(moment, true).apply();
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Save and delete without asking each time?")
                .setMessage("Android asks before ImgEdt changes or deletes a photo. Turn on "
                        + "\"Media management\" for ImgEdt once to stop that. You can also do it later in Settings.")
                .setPositiveButton("Turn on", (d, w) -> {
                    try {
                        activity.startActivityForResult(settingsIntent(activity), requestCode);
                    } catch (RuntimeException e) {
                        declined.run();
                    }
                })
                .setNegativeButton("Not now", (d, w) -> declined.run())
                .setCancelable(false)
                .show();
        return true;
    }
}
