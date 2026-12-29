package com.imgedt.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.IntentSender;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Deletes photos, always after asking. Android 11 and later move them to the system
 * trash, so they can come back for about 30 days, and their history waits for them.
 */
public final class Deleter {

    public static final int REQUEST_DELETE = 105;
    public static final int REQUEST_RESTORE = 107;
    private static final int REQUEST_MANAGE_MEDIA = 106;

    public interface Done {
        /** @param gone the photos that were deleted */
        void deleted(List<Uri> gone);
    }

    private final Activity activity;
    private final Done done;
    private List<Uri> pending;
    private List<Uri> restoring;
    private Done restored;
    /** Waiting while the person looks at Android's "Media management" page. */
    private List<Uri> waiting;

    public Deleter(Activity activity, Done done) {
        this.activity = activity;
        this.done = done;
    }

    /** Only photos in the gallery can be deleted. */
    public static boolean canDelete(Uri uri) {
        return PhotoWriter.isMediaStore(uri);
    }

    public void delete(List<Uri> uris) {
        final List<Uri> photos = new ArrayList<>();
        for (Uri u : uris) {
            if (canDelete(u)) photos.add(u);
        }
        if (photos.isEmpty()) return;
        waiting = photos;
        if (ManageMedia.offer(activity, ManageMedia.FIRST_DELETE, REQUEST_MANAGE_MEDIA, () -> delete(photos))) {
            return;
        }
        waiting = null;
        boolean single = photos.size() == 1;
        String what = single ? "this photo" : photos.size() + " photos";
        boolean edited = single && PhotoHistory.has(activity, photos.get(0));
        // Without "Media management", Android 11 and later show their own question.
        boolean systemAsks = Build.VERSION.SDK_INT >= 30 && !ManageMedia.isOn(activity);
        if (systemAsks && !edited) {
            remove(photos);
            return;
        }
        String after = Build.VERSION.SDK_INT >= 30
                ? "It can be restored from the trash for about 30 days."
                : "This can't be undone.";
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity,
                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Delete " + what + "?")
                .setMessage(edited
                        ? "Delete photo: " + after + "\n\nDelete original and history: keeps the photo as it looks now, and can't be undone."
                        : after.replace("It ", single ? "It " : "They "))
                .setPositiveButton("Delete photo" + (single ? "" : "s"), (d, w) -> remove(photos))
                .setNegativeButton("Cancel", null);
        if (edited) {
            dialog.setNeutralButton("Delete original and history", (d, w) -> {
                final Uri uri = photos.get(0);
                // Write any last change into the photo before its history goes.
                SaveQueue.save(activity, uri);
                SaveQueue.whenDone(() -> {
                    if (PhotoHistory.isPending(activity, uri)) {
                        Toast.makeText(activity, "The photo couldn't be saved, so its history was kept",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PhotoHistory.forgetOriginal(activity, SaveQueue.resolve(uri));
                    done.deleted(new ArrayList<Uri>());
                });
            });
        }
        dialog.show();
    }

    private void remove(List<Uri> photos) {
        pending = photos;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                PendingIntent ask = MediaStore.createTrashRequest(activity.getContentResolver(), photos, true);
                activity.startIntentSenderForResult(ask.getIntentSender(), REQUEST_DELETE, null, 0, 0, 0);
                return;
            }
            List<Uri> gone = new ArrayList<>();
            for (Uri u : photos) {
                try {
                    activity.getContentResolver().delete(u, null, null);
                    PhotoHistory.forget(activity, u);
                    gone.add(u);
                } catch (SecurityException e) {
                    if (Build.VERSION.SDK_INT == 29 && e instanceof RecoverableSecurityException) {
                        pending = new ArrayList<>(photos.subList(photos.indexOf(u), photos.size()));
                        finished(gone);
                        activity.startIntentSenderForResult(((RecoverableSecurityException) e).getUserAction()
                                .getActionIntent().getIntentSender(), REQUEST_DELETE, null, 0, 0, 0);
                        return;
                    }
                    Toast.makeText(activity, "ImgEdt wasn't allowed to delete this photo", Toast.LENGTH_SHORT).show();
                }
            }
            pending = null;
            finished(gone);
        } catch (IntentSender.SendIntentException | RuntimeException e) {
            pending = null;
            Toast.makeText(activity, "Couldn't delete", Toast.LENGTH_SHORT).show();
        }
    }

    /** True when deleted photos go to the trash, so a delete can be taken back. */
    public static boolean canRestore() {
        return Build.VERSION.SDK_INT >= 30;
    }

    /**
     * Takes photos back out of the trash: the Undo after a delete. Android 11 and later.
     *
     * @param then told which photos came back
     */
    public void restore(List<Uri> uris, Done then) {
        if (!canRestore() || uris.isEmpty()) return;
        restoring = new ArrayList<>(uris);
        restored = then;
        try {
            PendingIntent ask = MediaStore.createTrashRequest(activity.getContentResolver(), restoring, false);
            activity.startIntentSenderForResult(ask.getIntentSender(), REQUEST_RESTORE, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException | RuntimeException e) {
            restoring = null;
            Toast.makeText(activity, "Couldn't bring the photos back", Toast.LENGTH_SHORT).show();
        }
    }

    private void finished(List<Uri> gone) {
        if (!gone.isEmpty()) done.deleted(gone);
    }

    public void onActivityResult(int requestCode, int resultCode) {
        if (requestCode == REQUEST_MANAGE_MEDIA) {
            // On or not, carry on with what was being deleted.
            List<Uri> photos = waiting;
            waiting = null;
            if (photos != null) delete(photos);
            return;
        }
        if (requestCode == REQUEST_RESTORE) {
            List<Uri> back = restoring;
            Done then = restored;
            restoring = null;
            restored = null;
            if (back != null && then != null && resultCode == Activity.RESULT_OK) then.deleted(back);
            return;
        }
        if (requestCode != REQUEST_DELETE) return;
        List<Uri> photos = pending;
        pending = null;
        if (photos == null || resultCode != Activity.RESULT_OK) return;
        if (Build.VERSION.SDK_INT >= 30) finished(photos);
        else remove(photos); // Android 10 allows it now: do it.
    }
}
