package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves photos between folders. A photo keeps its media store record, and so its URI,
 * which is what its edit history is kept under. Ask {@link WriteAccess} first.
 */
public final class Mover {

    public interface Done {
        void moved(int moved, int failed);
    }

    private Mover() {
    }

    /** A folder name made from what was typed, or null when nothing usable is left. */
    public static String albumName(String typed) {
        if (typed == null) return null;
        String name = typed.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", " ").trim()
                .replaceAll("^[. ]+", "").trim();
        return name.isEmpty() ? null : name;
    }

    /** {@code name}, or "name (1).jpg" and so on when the folder already has one. */
    static String freeName(String name, CopyName.Taken taken) {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        String candidate = name;
        for (int n = 1; taken.contains(candidate); n++) candidate = stem + " (" + n + ")" + ext;
        return candidate;
    }

    /**
     * @param dir  the folder to move into, relative to shared storage: "Pictures/Trips/"
     * @param done called on the main thread; photos already there count as neither
     */
    public static void move(Context context, List<Uri> uris, String dir, Done done) {
        final Context app = context.getApplicationContext();
        final List<Uri> photos = new ArrayList<>(uris);
        SaveQueue.afterWrites(() -> {
            int moved = 0, failed = 0;
            for (Uri uri : photos) {
                try {
                    if (moveOne(app, SaveQueue.resolve(uri), dir)) moved++;
                } catch (IOException | RuntimeException e) {
                    failed++;
                }
            }
            final int m = moved, f = failed;
            new Handler(Looper.getMainLooper()).post(() -> done.moved(m, f));
        });
    }

    @SuppressWarnings("deprecation")
    private static boolean moveOne(Context app, Uri uri, String dir) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        boolean relative = Build.VERSION.SDK_INT >= 29;
        String name, at;
        try (Cursor c = resolver.query(uri, new String[]{MediaStore.MediaColumns.DISPLAY_NAME,
                relative ? MediaStore.MediaColumns.RELATIVE_PATH : MediaStore.MediaColumns.DATA},
                null, null, null)) {
            if (c == null || !c.moveToFirst()) throw new IOException("Gone: " + uri);
            name = c.getString(0);
            at = c.getString(1);
        }
        ContentValues v = new ContentValues();
        if (relative) {
            if (dir.equals(at)) return false;
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir);
            v.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    freeName(name, n -> SaveQueue.exists(resolver, dir, n)));
            if (resolver.update(uri, v, null, null) < 1) throw new IOException("Not moved: " + uri);
            return true;
        }
        // Before Android 10: move the file, then point its record at the new place.
        File from = new File(at);
        File folder = new File(Environment.getExternalStorageDirectory(), dir);
        if (folder.equals(from.getParentFile())) return false;
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create " + folder);
        File to = new File(folder, freeName(from.getName(), n -> new File(folder, n).exists()));
        if (!from.renameTo(to)) throw new IOException("Not moved: " + from);
        v.put(MediaStore.MediaColumns.DATA, to.getAbsolutePath());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, to.getName());
        resolver.update(uri, v, null, null);
        MediaScannerConnection.scanFile(app, new String[]{to.getAbsolutePath()}, null, null);
        return true;
    }
}
