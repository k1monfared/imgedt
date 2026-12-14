package com.imgedt.app.gallery;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reads the device's photos from MediaStore, newest first. */
public final class MediaQuery {

    private MediaQuery() {
    }

    public static final Uri COLLECTION = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

    /** Android 14's "Allow limited access" permission. */
    public static final String READ_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    /** The permissions the gallery asks for on this Android version. */
    public static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES, READ_SELECTED};
        } else if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES};
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    public enum Access { FULL, PARTIAL, NONE }

    public static Access access(Context context) {
        if (Build.VERSION.SDK_INT < 23) return Access.FULL;
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                == PackageManager.PERMISSION_GRANTED) {
            return Access.FULL;
        }
        if (Build.VERSION.SDK_INT >= 34
                && context.checkSelfPermission(READ_SELECTED) == PackageManager.PERMISSION_GRANTED) {
            return Access.PARTIAL;
        }
        if (Build.VERSION.SDK_INT < 33
                && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            return Access.FULL;
        }
        return Access.NONE;
    }

    public static Uri uriFor(long id) {
        return ContentUris.withAppendedId(COLLECTION, id);
    }

    /** All photos the app can see, newest first by date taken. Returns an empty list on failure. */
    public static List<PhotoItem> load(ContentResolver resolver) {
        List<PhotoItem> out = new ArrayList<>();
        // Before Android 10 there is only the full path of the file.
        String where = Build.VERSION.SDK_INT >= 29
                ? MediaStore.MediaColumns.RELATIVE_PATH : MediaStore.MediaColumns.DATA;
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED,
                where,
                MediaStore.Images.Media.SIZE,
        };
        try (Cursor c = resolver.query(COLLECTION, projection, null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (c == null) return out;
            while (c.moveToNext()) {
                // Downloads and screenshots often have no date taken: use when they arrived.
                long taken = c.isNull(1) ? 0 : c.getLong(1);
                String dir = c.isNull(4) ? "" : c.getString(4);
                if (Build.VERSION.SDK_INT < 29) dir = relative(dir);
                out.add(new PhotoItem(c.getLong(0), dir, taken > 0 ? taken : c.getLong(2) * 1000L,
                        c.isNull(3) ? 0 : c.getLong(3), c.isNull(5) ? 0 : c.getLong(5)));
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        Collections.sort(out, (a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    /** "/storage/emulated/0/Pictures/a.jpg" gives "Pictures/". */
    private static String relative(String file) {
        String root = android.os.Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
        String path = file.startsWith(root) ? file.substring(root.length())
                : file.replaceFirst("^/storage/[^/]+/", "");
        return path.substring(0, path.lastIndexOf('/') + 1);
    }
}
