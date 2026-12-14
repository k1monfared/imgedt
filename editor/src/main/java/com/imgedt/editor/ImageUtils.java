package com.imgedt.editor;

import android.content.pm.PackageManager;
import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared image loading and saving utilities.
 *
 * Uses only platform APIs (no AndroidX) to keep the app small.
 */
public final class ImageUtils {

    /**
     * Android blanks the location in a photo's data unless the original is asked for.
     * Anything that reads bytes to keep or to write back must go through this.
     */
    static Uri unredacted(Context context, Uri uri) {
        if (Build.VERSION.SDK_INT >= 29 && PhotoWriter.isMediaStore(uri)
                && uri.getPath() != null && uri.getPath().startsWith("/external")
                && context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            return MediaStore.setRequireOriginal(uri);
        }
        return uri;
    }

    /**
     * Longest side we decode to. Large enough for full quality on phones,
     * small enough to fit in a GL texture on most GPUs and in memory
     * (4096 x 3072 ARGB is 48 MB).
     */
    public static final int MAX_SIDE = 4096;

    /** Folder (under Pictures) where edited photos are saved. */
    public static final String SAVE_FOLDER = "ImgEdt";

    private ImageUtils() {}

    /**
     * Decode a bitmap from a content URI, downsampling so that the longest side
     * is at most {@link #MAX_SIDE}, and apply EXIF orientation. Returns null on failure.
     */
    public static Bitmap decodeBitmapWithOrientation(ContentResolver resolver, Uri uri) {
        return decodeBitmapWithOrientation(resolver, uri, MAX_SIDE);
    }

    public static Bitmap decodeBitmapWithOrientation(ContentResolver resolver, Uri uri, int maxSide) {
        int orientation = readExifOrientation(resolver, uri);

        // 1. Read bounds only
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
        } catch (Exception e) {
            return null;
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        // 2. Decode with a power-of-two sample size, then scale to the exact limit
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        opts.inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSide);
        Bitmap bitmap;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            bitmap = BitmapFactory.decodeStream(in, null, opts);
        } catch (OutOfMemoryError | Exception e) {
            return null;
        }
        if (bitmap == null) return null;

        float scale = fitScale(bitmap.getWidth(), bitmap.getHeight(), maxSide);
        Matrix matrix = new Matrix();
        if (scale < 1f) matrix.postScale(scale, scale);
        boolean rotated = applyExifOrientation(matrix, orientation);
        if (!rotated && scale >= 1f) return bitmap;

        try {
            Bitmap result = Bitmap.createBitmap(bitmap, 0, 0,
                    bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (result != bitmap) bitmap.recycle();
            return result;
        } catch (OutOfMemoryError e) {
            return bitmap;
        }
    }

    /** Largest power-of-two sample size that keeps the longest side at or above maxSide. */
    public static int computeSampleSize(int width, int height, int maxSide) {
        int sample = 1;
        int longest = Math.max(width, height);
        while (longest / (sample * 2) >= maxSide) {
            sample *= 2;
        }
        return sample;
    }

    /** Scale factor (at most 1) that makes the longest side fit in maxSide. */
    public static float fitScale(int width, int height, int maxSide) {
        int longest = Math.max(width, height);
        if (longest <= maxSide || longest <= 0) return 1f;
        return (float) maxSide / longest;
    }

    private static int queryMediaOrientation(ContentResolver resolver, Uri uri) {
        try (android.database.Cursor c = resolver.query(uri,
                new String[]{android.provider.MediaStore.Images.ImageColumns.ORIENTATION},
                null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getInt(0);
        } catch (RuntimeException ignored) {
            // Not a media store item, or the column is missing
        }
        return 0;
    }

    /** Maps a clockwise angle to the matching EXIF orientation value. */
    static int exifFromDegrees(int degrees) {
        switch (((degrees % 360) + 360) % 360) {
            case 90:
                return ExifInterface.ORIENTATION_ROTATE_90;
            case 180:
                return ExifInterface.ORIENTATION_ROTATE_180;
            case 270:
                return ExifInterface.ORIENTATION_ROTATE_270;
            default:
                return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static int readExifOrientation(ContentResolver resolver, Uri uri) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                try (InputStream in = resolver.openInputStream(uri)) {
                    if (in != null) {
                        orientation = new ExifInterface(in).getAttributeInt(
                                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    }
                }
            } else if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                orientation = new ExifInterface(uri.getPath()).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } else if ("content".equals(uri.getScheme())) {
                // Android 5 and 6 can't read EXIF from a stream; the media store keeps the angle
                orientation = exifFromDegrees(queryMediaOrientation(resolver, uri));
            }
        } catch (Exception ignored) {
        }
        return orientation;
    }

    /** Post-concatenates the EXIF transform. Returns true if it changed the matrix. */
    static boolean applyExifOrientation(Matrix matrix, int orientation) {
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90);
                return true;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180);
                return true;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270);
                return true;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.postScale(-1, 1);
                return true;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.postScale(1, -1);
                return true;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.postRotate(90);
                matrix.postScale(-1, 1);
                return true;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.postRotate(270);
                matrix.postScale(-1, 1);
                return true;
            default:
                return false;
        }
    }

    /** True if saving needs the legacy WRITE_EXTERNAL_STORAGE permission (API 23 to 28). */
    public static boolean needsLegacyWritePermission() {
        return Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29;
    }

    /** Writes a photo's bytes to a stream. */
    interface JpegWriter {
        void write(OutputStream out) throws IOException;
    }

    /**
     * Save a bitmap as JPEG to Pictures/ImgEdt. Works on every API level:
     * MediaStore with RELATIVE_PATH on API 29+, a plain file plus a media scan below.
     * Returns the saved item's URI, or throws on failure.
     */
    public static Uri saveToGallery(Context context, Bitmap bitmap) throws IOException {
        return saveToGallery(context, bitmap, Collections.<String, String>emptyMap());
    }

    /**
     * Like {@link #saveToGallery(Context, Bitmap)}, and also writes the given EXIF tags
     * (see {@link #readKeptExif}) so the copy keeps the original's date taken.
     */
    public static Uri saveToGallery(Context context, Bitmap bitmap, Map<String, String> exif)
            throws IOException {
        if (exif == null || exif.isEmpty()) {
            return saveToGallery(context, out -> {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                    throw new IOException("Could not write image");
                }
            });
        }
        // ExifInterface edits files, not streams, so write a temporary file first.
        File temp = File.createTempFile("save_", ".jpg", context.getCacheDir());
        try {
            writeJpeg(bitmap, temp);
            writeExif(temp, exif);
            return copyToGallery(context, Uri.fromFile(temp));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    private static void writeJpeg(Bitmap bitmap, File file) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)) {
                throw new IOException("Could not write image");
            }
        }
    }

    /**
     * EXIF tags copied from the original to an edited photo: when and where it was
     * taken and with what camera. Orientation and the thumbnail are left out on
     * purpose: the edited pixels are already upright.
     */
    static final String[] KEPT_EXIF_TAGS = {
            "DateTimeOriginal", "DateTimeDigitized", "SubSecTimeOriginal",
            "OffsetTimeOriginal", "OffsetTimeDigitized", "Make", "Model",
            "GPSLatitude", "GPSLatitudeRef", "GPSLongitude", "GPSLongitudeRef",
            "GPSAltitude", "GPSAltitudeRef", "GPSDateStamp", "GPSTimeStamp", "GPSProcessingMethod",
    };

    /** The same tags without the place, for a photo that is being shared. */
    public static Map<String, String> withoutLocation(Map<String, String> tags) {
        Map<String, String> out = new LinkedHashMap<>(tags);
        for (java.util.Iterator<String> i = out.keySet().iterator(); i.hasNext(); ) {
            if (i.next().startsWith("GPS")) i.remove();
        }
        return out;
    }

    /** Reads {@link #KEPT_EXIF_TAGS} from a photo. Returns an empty map if it has none or can't be read. */
    public static Map<String, String> readKeptExif(ContentResolver resolver, Uri uri) {
        Map<String, String> out = new LinkedHashMap<>();
        if (uri == null) return out;
        try {
            ExifInterface exif;
            InputStream in = null;
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                exif = new ExifInterface(uri.getPath());
            } else if (Build.VERSION.SDK_INT >= 24) {
                in = resolver.openInputStream(uri);
                if (in == null) return out;
                exif = new ExifInterface(in);
            } else {
                return out;
            }
            try {
                for (String tag : KEPT_EXIF_TAGS) {
                    String v = exif.getAttribute(tag);
                    if (v != null && !v.trim().isEmpty()) out.put(tag, v);
                }
            } finally {
                if (in != null) in.close();
            }
        } catch (IOException | RuntimeException ignored) {
            // A photo without readable EXIF just saves without these tags.
        }
        return out;
    }

    /** Writes tags into a JPEG file. Best effort: a failure leaves the photo as it is. */
    static void writeExif(File file, Map<String, String> tags) {
        if (tags == null || tags.isEmpty()) return;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            for (Map.Entry<String, String> e : tags.entrySet()) {
                exif.setAttribute(e.getKey(), e.getValue());
            }
            exif.saveAttributes();
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /**
     * Copies an already-encoded JPEG (such as an edited photo in the share folder)
     * to Pictures/ImgEdt byte for byte, without decoding it again.
     */
    public static Uri copyToGallery(Context context, Uri source) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        return saveToGallery(context, out -> {
            try (InputStream in = resolver.openInputStream(source)) {
                if (in == null) throw new IOException("Could not read " + source);
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        });
    }

    private static Uri saveToGallery(Context context, JpegWriter writer) throws IOException {
        String name = "IMG_" + System.currentTimeMillis() + "_" + (SAVE_COUNTER++ % 1000) + ".jpg";
        ContentResolver resolver = context.getContentResolver();

        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/" + SAVE_FOLDER);
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("Could not create gallery entry");
            try (OutputStream os = resolver.openOutputStream(uri)) {
                if (os == null) throw new IOException("Could not write image");
                writer.write(os);
            } catch (IOException | RuntimeException e) {
                resolver.delete(uri, null, null);
                throw e;
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            return uri;
        }

        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), SAVE_FOLDER);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Could not create folder");
        File file = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            writer.write(fos);
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw e;
        }
        MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()},
                new String[]{"image/jpeg"}, null);
        return Uri.fromFile(file);
    }

    private static int SAVE_COUNTER = 0;

    /** Share files are kept a day, long enough for the receiving app to read them. */
    static final long SHARE_FILE_MAX_AGE_MS = 24L * 60 * 60 * 1000;

    static boolean isStaleShareFile(long lastModified, long now) {
        return now - lastModified > SHARE_FILE_MAX_AGE_MS;
    }

    /** Deletes share files older than a day. */
    public static void pruneShareFiles(Context context) {
        File[] old = ShareProvider.shareDir(context).listFiles();
        if (old == null) return;
        long now = System.currentTimeMillis();
        for (File f : old) {
            if (isStaleShareFile(f.lastModified(), now)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /**
     * Writes a JPEG into the private share folder and returns a content URI that
     * other apps can be granted. Earlier files from today are kept, so several
     * edited photos can be shared together.
     */
    public static Uri writeShareFile(Context context, Bitmap bitmap) throws IOException {
        return writeShareFile(context, bitmap, Collections.<String, String>emptyMap());
    }

    /** Like {@link #writeShareFile(Context, Bitmap)}, keeping the given EXIF tags. */
    public static Uri writeShareFile(Context context, Bitmap bitmap, Map<String, String> exif)
            throws IOException {
        pruneShareFiles(context);
        File dir = ShareProvider.shareDir(context);
        File file = File.createTempFile("IMG_" + System.currentTimeMillis() + "_", ".jpg", dir);
        try {
            writeJpeg(bitmap, file);
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw e;
        }
        writeExif(file, exif);
        return ShareProvider.uriFor(context, file);
    }
}
