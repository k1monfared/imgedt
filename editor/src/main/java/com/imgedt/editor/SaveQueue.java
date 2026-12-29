package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.filter.FilterRenderer;
import com.imgedt.editor.history.DrawOpCodec;
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.paint.DrawOp;
import com.imgedt.editor.paint.OverlayPainter;

import java.io.File;
import java.io.FileOutputStream;
import com.imgedt.editor.metadata.Captions;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Writes edits into their photos in the background. It works from the stored history,
 * so it needs no editor screen and a swipe never waits for it.
 */
public final class SaveQueue {

    /** Told on the main thread. */
    public interface Listener {
        default void onSaved(Uri uri) {
        }

        /** The edits of {@code from} went into a new photo, {@code to}. */
        default void onMoved(Uri from, Uri to) {
        }

        /** Android wants the person's agreement before {@code uri} can change. */
        default void onNeedsConsent(Uri uri, IntentSender consent) {
        }

        default void onNeedsPermission(Uri uri) {
        }

        default void onFailed(Uri uri, String message) {
        }
    }

    /** History files and layers, in the order they were made. */
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();
    /** Rendering and writing photos. */
    private static final ExecutorService RENDER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<Uri, Uri> MOVED = new HashMap<>();
    /** On Android 10, the person said no to the storage permission: ask per photo instead. */
    private static volatile boolean legacyPermissionRefused;

    private SaveQueue() {
    }

    public static void addListener(Listener l) {
        LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    static void refuseLegacyPermission() {
        legacyPermissionRefused = true;
    }

    /** Runs history file work after everything queued before it. */
    public static void disk(Runnable work) {
        DISK.execute(work);
    }

    /** Runs work that changes photo files, after the writes already queued. */
    static void afterWrites(Runnable work) {
        RENDER.execute(work);
    }

    /** Writes the photo if its history is ahead of it. */
    public static void save(Context context, Uri uri) {
        final Context app = context.getApplicationContext();
        RENDER.execute(() -> write(app, resolve(uri), false));
    }

    /** Android or the person won't let the photo change: its edits go into a copy. */
    static void saveAsCopy(Context context, Uri uri) {
        final Context app = context.getApplicationContext();
        RENDER.execute(() -> write(app, resolve(uri), true));
    }

    /** Retries every photo that is behind its history. */
    public static void flush(Context context) {
        final Context app = context.getApplicationContext();
        DISK.execute(() -> {
            for (Uri uri : PhotoHistory.pending(app)) save(app, uri);
        });
    }

    /** Runs {@code then} on the main thread once the writes queued so far are done. */
    public static void whenDone(Runnable then) {
        DISK.execute(() -> RENDER.execute(() -> MAIN.post(then)));
    }

    /** Where a photo's edits live now, if they moved to a copy. */
    public static synchronized Uri resolve(Uri uri) {
        Uri to;
        while ((to = MOVED.get(uri)) != null) uri = to;
        return uri;
    }

    /** Saves the photo as it looks now as a new photo beside it. */
    public static void copy(Context context, Uri uri, CopyDone done) {
        final Context app = context.getApplicationContext();
        DISK.execute(() -> RENDER.execute(() -> {
            Uri made = null;
            try {
                Uri from = resolve(uri);
                EditHistory h = PhotoHistory.load(app, from);
                EditStep step = h != null ? h.current()
                        : PhotoHistory.untouched(PhotoHistory.fileCaption(app, from));
                made = insertCopy(app, from, step);
                if (!step.caption.isEmpty()) {
                    PhotoHistory.begin(app, made, false);
                    PhotoHistory.store(app, made, new EditHistory(PhotoHistory.untouched(step.caption)));
                }
            } catch (Exception | OutOfMemoryError e) {
                made = null;
            }
            final Uri result = made;
            MAIN.post(() -> done.done(result));
        }));
    }

    public interface CopyDone {
        /** @param copy the new photo, or null if it couldn't be made */
        void done(Uri copy);
    }

    // ------------------------------------------------------------ writing

    private static void write(Context app, Uri uri, boolean asCopy) {
        try {
            DISK.submit(() -> { }).get(); // the newest steps and layers are on disk
        } catch (InterruptedException | ExecutionException e) {
            return;
        }
        if (!PhotoHistory.isPending(app, uri)) return;
        EditHistory h = PhotoHistory.load(app, uri);
        PhotoHistory.Meta meta = PhotoHistory.meta(app, uri);
        if (h == null || meta == null) return;
        EditStep step = h.current();
        File encoded = null;
        try {
            ContentResolver resolver = app.getContentResolver();
            Bitmap.CompressFormat format = PhotoWriter.formatFor(resolver.getType(uri));
            boolean captionOnly = step.samePixels(meta.saved);
            if (captionOnly && (asCopy || meta.copyOnly || format == null
                    || format == Bitmap.CompressFormat.WEBP)) {
                // A caption alone is no reason to make a copy: the app keeps it.
                PhotoHistory.wrote(app, meta, step, meta.written);
                return;
            }
            if (asCopy || meta.copyOnly || format == null) {
                moveIntoCopy(app, uri, step);
                return;
            }
            boolean untouched = step.samePixels(PhotoHistory.untouched(""));
            File original = PhotoHistory.originalFile(app, uri);
            if (captionOnly) {
                // The pixels in the file stay as they are: only its caption changes.
                PhotoHistory.keepOriginal(app, uri, uri);
                encoded = captionedBytes(app, uri, uri, step.caption);
            } else if (!untouched) {
                PhotoHistory.keepOriginal(app, uri, uri);
                encoded = encode(app, uri, step, format);
            } else if (original.isFile()) {
                encoded = captionedBytes(app, uri, Uri.fromFile(original), step.caption);
            } else {
                PhotoHistory.wrote(app, meta, step, meta.written); // nothing to write
                return;
            }
            File bytes = encoded;
            meta.writing = true;
            PhotoHistory.writeMeta(app, meta);
            PhotoWriter.Result res = PhotoWriter.writeOver(app, bytes, uri, !legacyPermissionRefused);
            if (res.written) {
                PhotoHistory.wrote(app, meta, step, PhotoHistory.fingerprint(bytes));
                tell(l -> l.onSaved(uri));
                return;
            }
            meta.writing = false;
            PhotoHistory.writeMeta(app, meta);
            if (res.consent != null) tell(l -> l.onNeedsConsent(uri, res.consent));
            else if (res.needsPermission) tell(l -> l.onNeedsPermission(uri));
            else moveIntoCopy(app, uri, step);
        } catch (Exception e) {
            tell(l -> l.onFailed(uri, "Couldn't save the photo"));
        } catch (OutOfMemoryError e) {
            tell(l -> l.onFailed(uri, "Not enough memory to save this photo"));
        } finally {
            if (encoded != null) //noinspection ResultOfMethodCallIgnored
                encoded.delete();
        }
    }

    /** For photos that can't or mustn't change: the edit goes into a copy, which takes over the history. */
    private static void moveIntoCopy(Context app, Uri uri, EditStep step) throws IOException {
        if (step.samePixels(PhotoHistory.untouched(""))) return;
        PhotoHistory.keepOriginal(app, uri, uri);
        Uri made = insertCopy(app, uri, step);
        PhotoHistory.move(app, uri, made);
        PhotoHistory.Meta meta = PhotoHistory.meta(app, made);
        if (meta == null) throw new IOException("History lost");
        PhotoHistory.wrote(app, meta, step, PhotoHistory.fingerprint(app, made));
        synchronized (SaveQueue.class) {
            MOVED.put(uri, made);
        }
        tell(l -> l.onMoved(uri, made));
    }

    private interface Call {
        void on(Listener l);
    }

    private static void tell(Call call) {
        MAIN.post(() -> {
            for (Listener l : LISTENERS) call.on(l);
        });
    }

    // ---------------------------------------------------------- rendering

    /** The cropped photo (or the original), for a step. */
    static Bitmap baseFor(Context context, Uri uri, EditStep step) {
        if (step.base != null) return PhotoHistory.readLayer(context, uri, step.base);
        return ImageUtils.decodeBitmapWithOrientation(context.getContentResolver(),
                PhotoHistory.sourceFor(context, uri));
    }

    /** The photo as it was before any edit. */
    static Bitmap originalFor(Context context, Uri uri) {
        return ImageUtils.decodeBitmapWithOrientation(context.getContentResolver(),
                PhotoHistory.sourceFor(context, uri));
    }

    /** A picture of {@code photo} with these adjustments, no longer than {@code maxSide}. */
    static Bitmap preview(Bitmap photo, FilterParams params, int maxSide) {
        FilterRenderer r = FilterRenderer.offscreen(params, 1, 1);
        r.setSourceBitmap(photo);
        r.start();
        try {
            Bitmap out = r.renderToBitmap(maxSide, false);
            return out != null ? out : photo;
        } finally {
            r.release();
        }
    }

    /** The drawing layer of {@code width} by {@code height}, or null when nothing is drawn. */
    static Bitmap overlayFor(Bitmap drawingBase, List<DrawOp> ops, int width, int height) {
        if (ops.isEmpty()) return drawingBase;
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (drawingBase != null) c.drawBitmap(drawingBase, null, new android.graphics.Rect(0, 0, width, height), null);
        for (DrawOp op : ops) {
            if (!(op instanceof DrawOp.Entity)) OverlayPainter.draw(c, op, 1f);
        }
        for (DrawOp op : ops) {
            if (op instanceof DrawOp.Entity) OverlayPainter.draw(c, op, 1f);
        }
        return out;
    }

    private static Bitmap render(Context app, Uri uri, EditStep step) throws IOException {
        Bitmap base = baseFor(app, uri, step);
        if (base == null) throw new IOException("Couldn't read the photo");
        Bitmap drawn = step.drawingBase == null ? null : PhotoHistory.readLayer(app, uri, step.drawingBase);
        Bitmap overlay = overlayFor(drawn, DrawOpCodec.decode(step.ops), base.getWidth(), base.getHeight());
        FilterParams params = new FilterParams();
        params.restoreState(step.floats, step.ints);
        FilterRenderer r = FilterRenderer.offscreen(params, 1, 1);
        r.setSourceBitmap(base);
        r.setOverlayBitmap(overlay);
        r.start();
        try {
            Bitmap out = r.renderToBitmap(0, true);
            if (out == null) throw new IOException("Couldn't render the photo");
            return out;
        } finally {
            r.release();
        }
    }

    private static File encode(Context app, Uri uri, EditStep step, Bitmap.CompressFormat format)
            throws IOException {
        Uri source = PhotoHistory.sourceFor(app, uri);
        Bitmap result = render(app, uri, step);
        try {
            File file = PhotoWriter.encode(app, result, format,
                    ImageUtils.readKeptExif(app.getContentResolver(), ImageUtils.unredacted(app, source)));
            Captions.apply(file, step.caption);
            return file;
        } finally {
            result.recycle();
        }
    }

    /** A temporary copy of {@code from} with this caption in it. */
    private static File captionedBytes(Context app, Uri target, Uri from, String caption) throws IOException {
        File file = File.createTempFile("caption_", null, app.getCacheDir());
        try (InputStream in = app.getContentResolver().openInputStream(ImageUtils.unredacted(app, from));
             OutputStream out = new FileOutputStream(file)) {
            if (in == null) throw new IOException("Could not read " + target);
            PhotoHistory.copy(in, out);
        }
        Captions.apply(file, caption);
        return file;
    }

    // ------------------------------------------------------------- copies

    private static Uri insertCopy(Context app, Uri from, EditStep step) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        String mime = resolver.getType(from);
        boolean untouched = step.samePixels(PhotoHistory.untouched(""));
        Bitmap.CompressFormat format = PhotoWriter.formatFor(mime);
        File temp = null;
        try {
            Uri bytes;
            if (untouched) {
                // Byte for byte, whatever the format, apart from a changed caption.
                temp = captionedBytes(app, from, from, step.caption);
                bytes = Uri.fromFile(temp);
            } else {
                if (format == null) format = Bitmap.CompressFormat.JPEG;
                temp = encode(app, from, step, format);
                bytes = Uri.fromFile(temp);
                mime = format == Bitmap.CompressFormat.PNG ? "image/png"
                        : format == Bitmap.CompressFormat.WEBP ? "image/webp" : "image/jpeg";
            }
            if (mime == null) mime = "image/jpeg";
            Uri made = insert(app, from, bytes, mime);
            MetadataState.inherit(app, from, made);
            return made;
        } finally {
            if (temp != null) //noinspection ResultOfMethodCallIgnored
                temp.delete();
        }
    }

    /** Puts {@code bytes} in the gallery beside {@code like}, under the next free copy name. */
    private static Uri insert(Context app, Uri like, Uri bytes, String mime) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        String name = null;
        String folder = null;
        try (Cursor c = resolver.query(like, Build.VERSION.SDK_INT >= 29
                ? new String[]{MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH}
                : new String[]{MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
                if (PhotoWriter.isMediaStore(like) && c.getColumnCount() > 1) folder = c.getString(1);
            }
        } catch (RuntimeException ignored) {
            // A provider without these columns: the copy gets a plain name in Pictures.
        }
        String ext = mime.substring(mime.indexOf('/') + 1).replace("jpeg", "jpg");

        if (Build.VERSION.SDK_INT >= 29) {
            if (folder == null) folder = Environment.DIRECTORY_PICTURES + "/" + ImageUtils.SAVE_FOLDER + "/";
            // Photos may only go under Pictures or DCIM.
            if (!folder.startsWith(Environment.DIRECTORY_PICTURES + "/")
                    && !folder.startsWith(Environment.DIRECTORY_DCIM + "/")) {
                folder = Environment.DIRECTORY_PICTURES + "/" + ImageUtils.SAVE_FOLDER + "/";
            }
            final String in = folder;
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, CopyName.next(name, ext, n -> exists(resolver, in, n)));
            v.put(MediaStore.Images.Media.MIME_TYPE, mime);
            v.put(MediaStore.Images.Media.RELATIVE_PATH, folder);
            v.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("Could not create gallery entry");
            try (InputStream in2 = resolver.openInputStream(bytes); OutputStream out = resolver.openOutputStream(uri)) {
                if (in2 == null || out == null) throw new IOException("Could not write image");
                PhotoHistory.copy(in2, out);
            } catch (IOException | RuntimeException e) {
                resolver.delete(uri, null, null);
                throw e;
            }
            v.clear();
            v.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, v, null, null);
            return uri;
        }

        File dir = folder != null ? new File(folder).getParentFile()
                : new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                ImageUtils.SAVE_FOLDER);
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) throw new IOException("Could not create folder");
        File file = new File(dir, CopyName.next(name, ext, n -> new File(dir, n).exists()));
        try (InputStream in = bytes.getScheme() != null && bytes.getScheme().equals("file")
                ? new FileInputStream(bytes.getPath()) : resolver.openInputStream(bytes);
             OutputStream out = new java.io.FileOutputStream(file)) {
            if (in == null) throw new IOException("Could not read the photo");
            PhotoHistory.copy(in, out);
        }
        // Wait for the media store to know the file, so the copy has a content URI.
        final Uri[] scanned = new Uri[1];
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        MediaScannerConnection.scanFile(app, new String[]{file.getAbsolutePath()}, new String[]{mime},
                (path, uri) -> {
                    scanned[0] = uri;
                    latch.countDown();
                });
        try {
            latch.await(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return scanned[0] != null ? scanned[0] : Uri.fromFile(file);
    }

    static boolean exists(ContentResolver resolver, String folder, String name) {
        try (Cursor c = resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                new String[]{folder, name}, null)) {
            return c != null && c.getCount() > 0;
        }
    }
}
