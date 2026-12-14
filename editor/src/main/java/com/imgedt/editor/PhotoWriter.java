package com.imgedt.editor;

import android.Manifest;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Map;

/**
 * Writes an edited photo over the file it came from.
 *
 * Android only lets an app change photos it didn't make after the person agrees:
 * on Android 11 and later through a system dialog for that photo
 * ({@link MediaStore#createWriteRequest}), which Android 12 and later skip once the
 * app has "Media management" access; on Android 10 through the storage permission
 * (the app keeps the old storage rules there), or the dialog attached to the refusal
 * ({@link RecoverableSecurityException}) if that permission was refused; and before
 * that through the storage permission. {@link #writeOver} reports which is needed.
 */
final class PhotoWriter {

    private PhotoWriter() {
    }

    /** The format the photo is saved in, matching its type, or null if it can't be written. */
    static Bitmap.CompressFormat formatFor(String mime) {
        if (mime == null) return null;
        switch (mime.toLowerCase(java.util.Locale.ROOT)) {
            case "image/jpeg":
            case "image/jpg":
            case "image/pjpeg":
                return Bitmap.CompressFormat.JPEG;
            case "image/png":
                return Bitmap.CompressFormat.PNG;
            case "image/webp":
                return Bitmap.CompressFormat.WEBP;
            default:
                return null;
        }
    }

    static boolean isMediaStore(Uri uri) {
        return uri != null && "content".equals(uri.getScheme()) && "media".equals(uri.getAuthority());
    }

    /** Encodes the photo into a temporary file, keeping the given EXIF tags in a JPEG. */
    static File encode(Context context, Bitmap bitmap, Bitmap.CompressFormat format,
                       Map<String, String> exif) throws IOException {
        String ext = format == Bitmap.CompressFormat.PNG ? ".png"
                : format == Bitmap.CompressFormat.JPEG ? ".jpg" : ".webp";
        File temp = File.createTempFile("replace_", ext, context.getCacheDir());
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (!bitmap.compress(format, format == Bitmap.CompressFormat.PNG ? 100 : 95, out)) {
                throw new IOException("Could not write image");
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw e;
        }
        if (format == Bitmap.CompressFormat.JPEG) {
            ImageUtils.writeExif(temp, exif != null ? exif : Collections.<String, String>emptyMap());
        }
        return temp;
    }

    /** What happened when writing over a photo. */
    static final class Result {
        /** True once the bytes are in the photo. */
        boolean written;
        /** A system dialog to ask the person, when Android wants their agreement first. */
        IntentSender consent;
        /** True when Android 9 or older needs the storage permission. */
        boolean needsPermission;
        /** Set when the photo can't be written at all. */
        Exception error;
    }

    /** Copies {@code source} over the photo at {@code target}, or says what's needed first. */
    static Result writeOver(Context context, File source, Uri target) {
        return writeOver(context, source, target, true);
    }

    /**
     * @param permissionFirst on Android 10, ask once for the storage permission (which
     *     covers every photo) before falling back to asking about this one photo
     */
    static Result writeOver(Context context, File source, Uri target, boolean permissionFirst) {
        Result r = new Result();
        ContentResolver resolver = context.getContentResolver();
        try {
            copyInto(resolver, source, target);
            r.written = true;
            MetadataState.rewritten(context, target, source.length());
            rescan(context, target);
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= 30 && isMediaStore(target)) {
                try {
                    PendingIntent pi = MediaStore.createWriteRequest(resolver,
                            Collections.singletonList(target));
                    r.consent = pi.getIntentSender();
                } catch (RuntimeException e2) {
                    r.error = e2;
                }
            } else if (Build.VERSION.SDK_INT == 29 && permissionFirst && isMediaStore(target)
                    && Environment.isExternalStorageLegacy()
                    && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                // Android 10 keeps the old storage rules for this app: one permission
                // lets it change any photo, so there is one question instead of one per photo.
                r.needsPermission = true;
            } else if (Build.VERSION.SDK_INT == 29 && e instanceof RecoverableSecurityException) {
                r.consent = ((RecoverableSecurityException) e).getUserAction()
                        .getActionIntent().getIntentSender();
            } else if (Build.VERSION.SDK_INT < 29 && isMediaStore(target)) {
                r.needsPermission = true;
            } else {
                r.error = e;
            }
        } catch (IOException | RuntimeException e) {
            r.error = e;
        }
        return r;
    }

    static void copyInto(ContentResolver resolver, File source, Uri target) throws IOException {
        // Opening the target empties it, so never start with nothing to put in.
        if (source.length() == 0) throw new IOException("Nothing to write to " + target);
        OutputStream os;
        try {
            os = resolver.openOutputStream(target, "wt");
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            // Some providers don't take "wt"; plain "w" also truncates for most of them.
            os = resolver.openOutputStream(target, "w");
        }
        if (os == null) throw new IOException("Could not open " + target);
        try (InputStream in = new FileInputStream(source); OutputStream out = os) {
            PhotoHistory.copy(in, out);
            PhotoHistory.sync(out);
        }
    }

    /**
     * Android 10 and later update the media store when a photo's file closes. Older
     * versions need a scan so the gallery shows the new size and thumbnail.
     */
    private static void rescan(Context context, Uri uri) {
        if (Build.VERSION.SDK_INT >= 29 || !isMediaStore(uri)) return;
        try (Cursor c = context.getContentResolver().query(uri,
                new String[]{MediaStore.Images.Media.DATA}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                MediaScannerConnection.scanFile(context.getApplicationContext(),
                        new String[]{c.getString(0)}, null, null);
            }
        } catch (RuntimeException ignored) {
        }
    }
}
