package com.imgedt.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.imgedt.editor.metadata.PhotoMetadata;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Removes or scrambles the metadata of one or several photos, in the photos themselves. */
public final class MetadataTool {

    private MetadataTool() {
    }

    /**
     * Confirms, asks Android for access, then does it. Nothing happens if the person
     * says no to either.
     *
     * @param starting run on the main thread just before the photos are changed
     * @param done     run on the main thread afterwards
     */
    static void ask(Activity activity, WriteAccess access, List<Uri> uris, boolean scramble,
                           Runnable starting, Runnable done) {
        final List<Uri> photos = new ArrayList<>(uris);
        if (photos.isEmpty()) return;
        String many = photos.size() == 1 ? "this photo" : "these " + photos.size() + " photos";
        String message = (scramble
                ? "Everything stored with " + many + " is removed, the caption included, and a random "
                        + "place, date and camera are put in instead."
                : "The location, dates, camera details, caption and anything else stored with " + many
                        + " are removed.")
                + " Which way up stays. This can't be undone.";
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(scramble ? "Scramble all metadata?" : "Delete all metadata?")
                .setMessage(message)
                .setPositiveButton(scramble ? "Scramble" : "Delete", (d, w) -> allowed(
                        activity, access, photos, scramble, starting, done))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void allowed(Activity activity, WriteAccess access, List<Uri> photos,
                                boolean scramble, Runnable starting, Runnable done) {
        List<Uri> inGallery = new ArrayList<>();
        for (Uri u : photos) {
            if (PhotoWriter.isMediaStore(u)) inGallery.add(u);
        }
        if (inGallery.isEmpty()) {
            Toast.makeText(activity, "Only photos in your gallery can be changed", Toast.LENGTH_LONG).show();
            return;
        }
        final Context app = activity.getApplicationContext();
        access.request(inGallery, () -> {
            starting.run();
            // Anything not yet written goes into the photos first.
            for (Uri u : inGallery) SaveQueue.save(app, u);
            SaveQueue.afterWrites(() -> {
                int changed = 0;
                for (Uri u : inGallery) {
                    try {
                        clean(app, SaveQueue.resolve(u), scramble);
                        changed++;
                    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
                        // Counted below; the photo is as it was.
                    }
                }
                final int ok = changed, failed = photos.size() - changed;
                new Handler(Looper.getMainLooper()).post(() -> {
                    String text = failed == 0
                            ? (scramble ? "Scrambled " : "Erased ") + ok + (ok == 1 ? " photo" : " photos")
                            : failed + (failed == 1 ? " photo" : " photos") + " couldn't be changed";
                    Toast.makeText(app, text, Toast.LENGTH_SHORT).show();
                    done.run();
                });
            });
        });
    }

    /** Cleans one photo and what the app keeps about it. Call off the main thread. */
    static void clean(Context app, Uri uri, boolean scramble) throws IOException {
        Bitmap.CompressFormat format = PhotoWriter.formatFor(app.getContentResolver().getType(uri));
        if (format == null) throw new IOException("Can't clean this kind of photo");
        final long seed = new Random().nextLong();
        PhotoHistory.Rewrite rewrite = (in, out) -> {
            if (scramble) PhotoMetadata.scramble(in, out, seed);
            else PhotoMetadata.erase(in, out);
        };
        File before = File.createTempFile("meta_in_", null, app.getCacheDir());
        File after = File.createTempFile("meta_out_", null, app.getCacheDir());
        try {
            try (InputStream in = app.getContentResolver().openInputStream(ImageUtils.unredacted(app, uri));
                 OutputStream out = new FileOutputStream(before)) {
                if (in == null) throw new IOException("Could not read " + uri);
                PhotoHistory.copy(in, out);
            }
            rewrite.apply(before, after);
            PhotoWriter.Result result = PhotoWriter.writeOver(app, after, uri, false);
            if (!result.written) {
                // A write that stopped part way would have damaged the photo.
                if (result.error instanceof IOException) PhotoWriter.writeOver(app, before, uri, false);
                throw new IOException("Could not write " + uri);
            }
            MetadataState.set(app, uri, scramble ? MetadataState.State.SCRAMBLED
                    : MetadataState.State.ERASED, after.length());
            PhotoHistory.cleaned(app, uri, PhotoHistory.fingerprint(after), rewrite);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            before.delete();
            //noinspection ResultOfMethodCallIgnored
            after.delete();
        }
    }
}
