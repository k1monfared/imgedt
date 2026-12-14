package com.imgedt.editor.metadata;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

import si.jakobkreft.exifremove.engine.ImageFormat;
import si.jakobkreft.exifremove.engine.MetadataStripper;

/**
 * Erases or scrambles everything a JPEG, PNG or WebP says about itself, without
 * re-encoding the picture. The stripping is EXIF Remove's; see THIRD_PARTY.md.
 */
public final class PhotoMetadata {

    // The ranges and camera list of EXIF Remove's ExifProcessor.
    private static final String[][] CAMERAS = {
            {"samsung", "SM-S911B"}, {"samsung", "SM-A546B"}, {"samsung", "SM-G991B"},
            {"Xiaomi", "2201116SG"}, {"Xiaomi", "23127PN0CG"}, {"motorola", "moto g84 5G"},
            {"OnePlus", "CPH2449"}, {"realme", "RMX3708"}, {"Fairphone", "FP4"}, {"Sony", "XQ-DQ54"},
    };
    private static final long TWENTY_YEARS_MS = 20L * 365 * 24 * 60 * 60 * 1000;

    private PhotoMetadata() {
    }

    /**
     * Writes {@code in} to {@code out} with no metadata. Only the orientation is put
     * back, or a photo taken sideways would turn over.
     */
    public static void erase(File in, File out) throws IOException {
        ImageFormat format = MetadataStripper.INSTANCE.detectFormat(in);
        if (format != ImageFormat.JPEG && format != ImageFormat.PNG && format != ImageFormat.WEBP) {
            throw new IOException("Can't clean this kind of file");
        }
        int orientation = new ExifInterface(in)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED);
        MetadataStripper.INSTANCE.strip(format, in, out, false, null);
        if (orientation > ExifInterface.ORIENTATION_NORMAL) {
            ExifInterface exif = new ExifInterface(out);
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(orientation));
            save(exif);
        }
    }

    /** Erases, then writes a random place, date and camera. The same seed gives the same ones. */
    public static void scramble(File in, File out, long seed) throws IOException {
        erase(in, out);
        Random random = new Random(seed);
        ExifInterface exif = new ExifInterface(out);
        exif.setLatLong(-55 + 125 * random.nextDouble(), -180 + 360 * random.nextDouble());
        long then = System.currentTimeMillis() - (long) (random.nextDouble() * TWENTY_YEARS_MS);
        String date = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(new Date(then));
        exif.setAttribute(ExifInterface.TAG_DATETIME, date);
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date);
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, date);
        String[] camera = CAMERAS[random.nextInt(CAMERAS.length)];
        exif.setAttribute(ExifInterface.TAG_MAKE, camera[0]);
        exif.setAttribute(ExifInterface.TAG_MODEL, camera[1]);
        save(exif);
    }

    private static void save(ExifInterface exif) throws IOException {
        // Values the library makes up while reading a file that has none of them.
        exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, null);
        exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, null);
        if ("0".equals(exif.getAttribute(ExifInterface.TAG_LIGHT_SOURCE))) {
            exif.setAttribute(ExifInterface.TAG_LIGHT_SOURCE, null);
        }
        exif.saveAttributes();
    }
}
