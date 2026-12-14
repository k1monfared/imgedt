package com.imgedt.editor;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

/**
 * Asks whatever Android wants asked before the save queue may change a photo. The
 * screen in front owns one, and passes on its activity and permission results.
 */
public final class SaveConsent implements SaveQueue.Listener {

    public static final int REQUEST_ACCESS = 103;
    private static final int REQUEST_MANAGE_MEDIA = 104;
    private static final int REQUEST_PERMISSION = 102;
    private final Activity activity;
    /** The photo being asked about; others stay pending and are asked about later. */
    private Uri asking;
    private IntentSender consent;

    public SaveConsent(Activity activity) {
        this.activity = activity;
    }

    @Override
    public void onNeedsConsent(Uri uri, IntentSender sender) {
        if (asking != null || activity.isFinishing()) return;
        asking = uri;
        consent = sender;
        if (!ManageMedia.offer(activity, ManageMedia.FIRST_SAVE, REQUEST_MANAGE_MEDIA, this::ask)) ask();
    }

    @Override
    public void onNeedsPermission(Uri uri) {
        if (asking != null || activity.isFinishing() || Build.VERSION.SDK_INT < 23) return;
        asking = uri;
        activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_PERMISSION);
    }

    private void ask() {
        try {
            activity.startIntentSenderForResult(consent, REQUEST_ACCESS, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException e) {
            answered(false);
        }
    }

    private void answered(boolean allowed) {
        Uri uri = asking;
        asking = null;
        consent = null;
        if (uri == null) return;
        if (allowed) SaveQueue.save(activity, uri);
        else SaveQueue.saveAsCopy(activity, uri);
    }

    public void onActivityResult(int requestCode, int resultCode) {
        if (requestCode == REQUEST_MANAGE_MEDIA) {
            // Whatever was chosen, try again: with the access on it just works.
            Uri uri = asking;
            asking = null;
            if (uri != null) SaveQueue.save(activity, uri);
        } else if (requestCode == REQUEST_ACCESS) {
            answered(resultCode == Activity.RESULT_OK);
        }
    }

    public void onRequestPermissionsResult(int requestCode, int[] results) {
        if (requestCode != REQUEST_PERMISSION) return;
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted && Build.VERSION.SDK_INT == 29) {
            // Android 10 can still ask about one photo at a time.
            SaveQueue.refuseLegacyPermission();
            answered(true);
        } else {
            answered(granted);
        }
    }
}
