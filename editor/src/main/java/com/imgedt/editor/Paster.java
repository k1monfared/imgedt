package com.imgedt.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Pastes the copied edits onto picked photos, and takes that back or does it again. */
public final class Paster {

    /** One photo a paste changed, and the step it got. */
    public static final class Change {
        public final Uri uri;
        final EditStep after;

        Change(Uri uri, EditStep after) {
            this.uri = uri;
            this.after = after;
        }
    }

    public interface Done {
        /** @param changes the photos that changed; ones that already looked like that aren't in it */
        void done(List<Change> changes, int failed);
    }

    private interface Edit {
        /** Changes {@code history}; null if this photo is to be left alone. */
        Change apply(EditHistory history);
    }

    private Paster() {
    }

    /** What was copied, and the choice to apply it to all of them. */
    public static void confirm(Activity activity, int photos, EditClipboard.Clip clip, Runnable apply) {
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Paste edits")
                .setMessage(clip.describe())
                .setPositiveButton("Apply to " + photos + (photos == 1 ? " photo" : " photos"),
                        (d, w) -> apply.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * Adds one step to each photo's history and writes the photos. Ask
     * {@link WriteAccess} first. {@code done} is called on the main thread.
     */
    public static void paste(Context context, List<Uri> photos, EditClipboard.Clip clip, Done done) {
        List<Change> targets = new ArrayList<>();
        for (Uri uri : photos) targets.add(new Change(uri, null));
        change(context, targets, target -> history -> history.push(clip.applyTo(history.current()))
                ? new Change(target.uri, history.current()) : null, done);
    }

    /**
     * Undoes the paste on each photo, or with {@code redo} does it again. A photo edited
     * since then is left alone and isn't in the result.
     */
    public static void step(Context context, List<Change> changes, boolean redo, Done done) {
        change(context, changes, target -> history -> {
            if (redo) {
                EditStep next = history.redo();
                if (next == null) return null;
                if (next.equals(target.after)) return target;
                history.undo();
                return null;
            }
            return history.current().equals(target.after) && history.undo() != null ? target : null;
        }, done);
    }

    private interface Plan {
        Edit of(Change target);
    }

    private static void change(Context context, List<Change> targets, Plan plan, Done done) {
        final Context app = context.getApplicationContext();
        final List<Change> all = new ArrayList<>(targets);
        SaveQueue.disk(() -> {
            final List<Change> changed = new ArrayList<>();
            int failed = 0;
            for (Change target : all) {
                try {
                    Uri at = SaveQueue.resolve(target.uri);
                    EditHistory h = PhotoHistory.load(app, at);
                    if (h == null) h = new EditHistory(PhotoHistory.untouched(PhotoHistory.fileCaption(app, at)));
                    Change made = plan.of(target).apply(h);
                    if (made == null) continue;
                    PhotoHistory.begin(app, at, false);
                    PhotoHistory.store(app, at, h);
                    SaveQueue.save(app, at);
                    changed.add(made);
                } catch (IOException | RuntimeException e) {
                    failed++;
                }
            }
            final int f = failed;
            SaveQueue.whenDone(() -> new Handler(Looper.getMainLooper()).post(() -> done.done(changed, f)));
        });
    }
}
