package com.imgedt.editor.metadata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

@RunWith(AndroidJUnit4.class)
public class PhotoMetadataTest {

    private final Context ctx = ApplicationProvider.getApplicationContext();

    private File photo(Bitmap.CompressFormat format, String name) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(0xFF336699);
        File f = new File(ctx.getCacheDir(), name);
        try (FileOutputStream out = new FileOutputStream(f)) {
            bmp.compress(format, 90, out);
        }
        ExifInterface exif = new ExifInterface(f);
        exif.setLatLong(51.5, -0.12);
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2020:05:06 07:08:09");
        exif.setAttribute(ExifInterface.TAG_MAKE, "Acme");
        exif.setAttribute(ExifInterface.TAG_MODEL, "Secret 9");
        exif.setAttribute(ExifInterface.TAG_ARTIST, "Someone");
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_ROTATE_90));
        exif.saveAttributes();
        // WebP holds no caption here.
        byte[] captioned = Captions.with(read(f), "my secret caption");
        if (captioned != null) try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(captioned);
        }
        return f;
    }

    private static byte[] read(File f) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) in.length()];
            in.readFully(b);
            return b;
        }
    }

    private static void assertNothingPersonal(File f) throws IOException {
        String raw = new String(read(f), "ISO-8859-1");
        for (String s : new String[]{"Acme", "Secret 9", "Someone", "2020:05:06", "secret caption"}) {
            assertTrue(s + " is still in the file", !raw.contains(s));
        }
        assertNull(Captions.read(read(f)));
    }

    private static int pixel(File f) {
        return BitmapFactory.decodeFile(f.getAbsolutePath()).getPixel(10, 10);
    }

    @Test
    public void eraseLeavesNothingButTheWayUp() throws IOException {
        for (Bitmap.CompressFormat format : new Bitmap.CompressFormat[]{
                Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.WEBP}) {
            File in = photo(format, "erase-in." + format);
            File out = new File(ctx.getCacheDir(), "erase-out." + format);
            PhotoMetadata.erase(in, out);
            assertNothingPersonal(out);
            ExifInterface exif = new ExifInterface(out);
            assertNull(format.name(), exif.getLatLong());
            assertNull(exif.getAttribute(ExifInterface.TAG_MAKE));
            assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
            assertEquals(ExifInterface.ORIENTATION_ROTATE_90,
                    exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0));
            assertEquals(pixel(in), pixel(out));
        }
    }

    @Test
    public void scrambleReplacesWhatWasThereWithRandomValues() throws IOException {
        File in = photo(Bitmap.CompressFormat.JPEG, "scramble-in.jpg");
        File one = new File(ctx.getCacheDir(), "scramble-1.jpg");
        File two = new File(ctx.getCacheDir(), "scramble-2.jpg");
        PhotoMetadata.scramble(in, one, 1);
        PhotoMetadata.scramble(in, two, 2);
        assertNothingPersonal(one);
        ExifInterface exif = new ExifInterface(one);
        double[] at = exif.getLatLong();
        assertNotNull(at);
        assertTrue(Math.abs(at[0] - 51.5) > 0.001 || Math.abs(at[1] + 0.12) > 0.001);
        assertNotNull(exif.getAttribute(ExifInterface.TAG_MAKE));
        assertNotNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
        assertNotEquals(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                new ExifInterface(two).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
    }

    @Test
    public void theSameSeedGivesTheSameValues() throws IOException {
        File in = photo(Bitmap.CompressFormat.JPEG, "seed-in.jpg");
        File one = new File(ctx.getCacheDir(), "seed-1.jpg");
        File two = new File(ctx.getCacheDir(), "seed-2.jpg");
        PhotoMetadata.scramble(in, one, 7);
        PhotoMetadata.scramble(in, two, 7);
        assertEquals(new ExifInterface(one).getAttribute(ExifInterface.TAG_GPS_LATITUDE),
                new ExifInterface(two).getAttribute(ExifInterface.TAG_GPS_LATITUDE));
    }

    @Test(expected = IOException.class)
    public void aFormatThatCannotBeCleanedIsRefused() throws IOException {
        File gif = new File(ctx.getCacheDir(), "a.gif");
        try (FileOutputStream out = new FileOutputStream(gif)) {
            out.write("GIF89a000000000000".getBytes("US-ASCII"));
        }
        PhotoMetadata.erase(gif, new File(ctx.getCacheDir(), "a.out"));
    }
}
