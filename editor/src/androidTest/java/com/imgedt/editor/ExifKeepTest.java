package com.imgedt.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.ExifInterface;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

/** An edited copy keeps when the photo was taken, and drops where. */
@RunWith(AndroidJUnit4.class)
public class ExifKeepTest {

    @Test
    public void savingKeepsLocationButSharingLeavesItOut() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.RED);

        File original = File.createTempFile("orig_", ".jpg", ctx.getCacheDir());
        try (FileOutputStream fos = new FileOutputStream(original)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
        }
        ExifInterface src = new ExifInterface(original.getAbsolutePath());
        src.setAttribute("DateTimeOriginal", "2025:07:04 18:30:00");
        src.setAttribute("Make", "TestCam");
        src.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "49/1,15/1,0/1");
        src.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N");
        src.saveAttributes();

        Map<String, String> kept = ImageUtils.readKeptExif(ctx.getContentResolver(), Uri.fromFile(original));
        assertEquals("2025:07:04 18:30:00", kept.get("DateTimeOriginal"));
        assertTrue(kept.containsKey(ExifInterface.TAG_GPS_LATITUDE));

        Uri shared = ImageUtils.writeShareFile(ctx, bmp, ImageUtils.withoutLocation(kept));
        ExifInterface out;
        try (InputStream in = ctx.getContentResolver().openInputStream(shared)) {
            out = new ExifInterface(in);
        }
        assertEquals("2025:07:04 18:30:00", out.getAttribute("DateTimeOriginal"));
        assertEquals("TestCam", out.getAttribute("Make"));
        assertNull(out.getAttribute(ExifInterface.TAG_GPS_LATITUDE));

        bmp.recycle();
        //noinspection ResultOfMethodCallIgnored
        original.delete();
    }

    @Test
    public void photoWithoutExifStillShares() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        Map<String, String> none = ImageUtils.readKeptExif(ctx.getContentResolver(),
                Uri.parse("content://com.imgedt.missing/none.jpg"));
        assertEquals(0, none.size());
        Uri shared = ImageUtils.writeShareFile(ctx, bmp, none);
        try (InputStream in = ctx.getContentResolver().openInputStream(shared)) {
            assertNull(new ExifInterface(in).getAttribute("DateTimeOriginal"));
        }
        bmp.recycle();
    }
}
