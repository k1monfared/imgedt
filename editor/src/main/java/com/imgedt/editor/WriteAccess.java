package com.imgedt.editor;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.Toast;

import java.util.List;

/**
 * Asks once for leave to change a whole batch of photos, before moving them or pasting
 * edits onto them. With "Media management" on, Android answers yes without showing anything.
 */
public final class WriteAccess {

    private static final int REQUEST_WRITE = 107;
    private static final int REQUEST_PERMISSION = 108;

    private final Activity activity;
    private Runnable granted;

    public WriteAccess(Activity activity) {
        this.activity = activity;
    }

    /** @param then runs once the photos may be changed; not at all if the person says no */
    public void request(List<Uri> photos, Runnable then) {
        if (photos.isEmpty()) return;
        granted = then;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                activity.startIntentSenderForResult(
                        MediaStore.createWriteRequest(activity.getContentResolver(), photos).getIntentSender(),
                        REQUEST_WRITE, null, 0, 0, 0);
            } catch (Exception e) {
                granted = null;
                Toast.makeText(activity, "Couldn't ask to change these photos", Toast.LENGTH_SHORT).show();
            }
        } else if (Build.VERSION.SDK_INT >= 23
                && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_PERMISSION);
        } else {
            run(true);
        }
    }

    public void onActivityResult(int requestCode, int resultCode) {
        if (requestCode == REQUEST_WRITE) run(resultCode == Activity.RESULT_OK);
    }

    public void onRequestPermissionsResult(int requestCode, int[] results) {
        if (requestCode != REQUEST_PERMISSION) return;
        run(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED);
    }

    private void run(boolean allowed) {
        Runnable then = granted;
        granted = null;
        if (allowed && then != null) then.run();
    }
}
