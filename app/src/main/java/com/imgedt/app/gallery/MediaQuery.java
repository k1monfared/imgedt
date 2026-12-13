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

    /** All photos the app can see, newest first. Returns an empty list on failure. */
    public static List<PhotoItem> load(ContentResolver resolver) {
        List<PhotoItem> out = new ArrayList<>();
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.BUCKET_ID,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED,
        };
        // DATE_TAKEN is missing for many downloads and screenshots; fall back to DATE_ADDED.
        String order = MediaStore.Images.Media.DATE_ADDED + " DESC";
        try (Cursor c = resolver.query(COLLECTION, projection, null, null, order)) {
            if (c == null) return out;
            int idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
            int bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID);
            int nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
            int takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN);
            int addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED);
            int modifiedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED);
            while (c.moveToNext()) {
                long added = c.getLong(addedCol) * 1000L;
                long taken = c.isNull(takenCol) ? 0 : c.getLong(takenCol);
                out.add(new PhotoItem(c.getLong(idCol), c.getLong(bucketCol),
                        c.getString(nameCol), Math.max(added, taken),
                        c.isNull(modifiedCol) ? 0 : c.getLong(modifiedCol)));
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }
}
