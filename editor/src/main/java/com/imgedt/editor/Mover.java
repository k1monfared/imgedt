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

    /** Where each moved photo was before, so a move can be taken back. */
    public static final class Place {
        public final String dir;
        public final String name;

        Place(String dir, String name) {
            this.dir = dir;
            this.name = name;
        }
    }

    public interface Tracked {
        /** @param from each photo that moved, and where it was */
        void moved(java.util.Map<Uri, Place> from, int failed);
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
        moveTracked(context, uris, dir, (from, failed) -> done.moved(from.size(), failed));
    }

    /** As {@link #move(Context, List, String, Done)}, telling where each photo was. */
    public static void moveTracked(Context context, List<Uri> uris, String dir, Tracked done) {
        java.util.Map<Uri, Place> to = new java.util.LinkedHashMap<>();
        for (Uri u : uris) to.put(u, new Place(dir, null));
        moveEach(context, to, done);
    }

    /** Puts photos back where they were: the Undo after a move. */
    public static void putBack(Context context, java.util.Map<Uri, Place> places, Tracked done) {
        moveEach(context, places, done);
    }

    private static void moveEach(Context context, java.util.Map<Uri, Place> to, Tracked done) {
        final Context app = context.getApplicationContext();
        final java.util.Map<Uri, Place> photos = new java.util.LinkedHashMap<>(to);
        SaveQueue.afterWrites(() -> {
            java.util.Map<Uri, Place> from = new java.util.LinkedHashMap<>();
            int failed = 0;
            for (java.util.Map.Entry<Uri, Place> e : photos.entrySet()) {
                try {
                    Uri at = SaveQueue.resolve(e.getKey());
                    Place was = moveOne(app, at, e.getValue().dir, e.getValue().name);
                    if (was != null) from.put(at, was);
                } catch (IOException | RuntimeException ex) {
                    failed++;
                }
            }
            final int f = failed;
            new Handler(Looper.getMainLooper()).post(() -> done.moved(from, f));
        });
    }

    @SuppressWarnings("deprecation")
    /** @return where the photo was, or null when it was already in {@code dir} */
    private static Place moveOne(Context app, Uri uri, String dir, String wanted) throws IOException {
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
        String asked = wanted != null ? wanted : name;
        if (relative) {
            if (dir.equals(at)) return null;
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir);
            v.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    freeName(asked, n -> SaveQueue.exists(resolver, dir, n)));
            if (resolver.update(uri, v, null, null) < 1) throw new IOException("Not moved: " + uri);
            return new Place(at, name);
        }
        // Before Android 10: move the file, then point its record at the new place.
        File from = new File(at);
        File root = Environment.getExternalStorageDirectory();
        File folder = new File(root, dir);
        if (folder.equals(from.getParentFile())) return null;
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create " + folder);
        File to = new File(folder, freeName(asked, n -> new File(folder, n).exists()));
        if (!from.renameTo(to)) throw new IOException("Not moved: " + from);
        v.put(MediaStore.MediaColumns.DATA, to.getAbsolutePath());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, to.getName());
        resolver.update(uri, v, null, null);
        MediaScannerConnection.scanFile(app, new String[]{to.getAbsolutePath()}, null, null);
        String parent = from.getParent() == null ? "" : from.getParent();
        String rootPath = root.getAbsolutePath();
        String was = parent.startsWith(rootPath) ? parent.substring(rootPath.length()) : parent;
        while (was.startsWith("/")) was = was.substring(1);
        return new Place(was.isEmpty() ? "" : was + "/", from.getName());
    }
}
