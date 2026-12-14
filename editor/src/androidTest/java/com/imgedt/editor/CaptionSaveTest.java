package com.imgedt.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.metadata.Captions;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** A caption and a location going into the photo file, and the metadata tools. */
@RunWith(AndroidJUnit4.class)
public class CaptionSaveTest {

    private Context ctx;
    private Uri uri;

    @Before
    public void setUp() throws Exception {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT >= 29);
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File local = File.createTempFile("cap_", ".jpg", ctx.getCacheDir());
        Bitmap b = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.GRAY);
        try (FileOutputStream out = new FileOutputStream(local)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        ExifInterface exif = new ExifInterface(local);
        exif.setLatLong(49.25, -123.1);
        exif.setAttribute(ExifInterface.TAG_MAKE, "TestCam");
        exif.saveAttributes();

        ContentResolver resolver = ctx.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "imgedt_cap_" + System.nanoTime() + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ImgEdtTest");
        uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        assertNotNull(uri);
        try (OutputStream os = resolver.openOutputStream(uri);
             InputStream in = new java.io.FileInputStream(local)) {
            PhotoHistory.copy(in, os);
        }
        PhotoHistory.forget(ctx, uri);
    }

    @After
    public void tearDown() {
        if (uri == null) return;
        PhotoHistory.forget(ctx, uri);
        ctx.getContentResolver().delete(uri, null, null);
    }

    private void save(EditHistory h) throws Exception {
        PhotoHistory.begin(ctx, uri, false);
        PhotoHistory.store(ctx, uri, h);
        SaveQueue.save(ctx, uri);
        CountDownLatch written = new CountDownLatch(1);
        SaveQueue.afterWrites(written::countDown);
        assertTrue(written.await(30, TimeUnit.SECONDS));
    }

    private static EditHistory captioned(String text) {
        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        h.push(PhotoHistory.untouched(text));
        return h;
    }

    private String inFile() throws Exception {
        return Captions.read(PhotoHistoryTest.read(uri));
    }

    private int pixel() throws Exception {
        byte[] bytes = PhotoHistoryTest.read(uri);
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length).getPixel(10, 10);
    }

    @Test
    public void aCaptionGoesIntoThePhotoAndComesBackWithoutTheHistory() throws Exception {
        int before = pixel();
        save(captioned("at the lake"));
        assertEquals("at the lake", inFile());
        assertEquals(before, pixel());

        PhotoHistory.forget(ctx, uri); // as after uninstalling
        assertEquals("at the lake", PhotoHistory.fileCaption(ctx, uri));
    }

    @Test
    public void undoingACaptionTakesItOutOfThePhoto() throws Exception {
        EditHistory h = captioned("oops");
        save(h);
        h = PhotoHistory.load(ctx, uri);
        h.undo();
        save(h);
        assertNull(inFile());
    }

    @Test
    public void removingMetadataAlsoCleansWhatTheAppKeeps() throws Exception {
        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        FilterParams p = new FilterParams();
        p.exposureValue = 40;
        h.push(new EditStep(p.floatState(), p.intState(), null, null, new byte[0], "secret"));
        save(h);

        MetadataTool.clean(ctx, uri, false);

        assertNull(inFile());
        assertNoPlace(ImageUtils.unredacted(ctx, uri));
        // The edit can still be undone, and doing so brings nothing back.
        EditHistory back = PhotoHistory.load(ctx, uri);
        assertNotNull(back);
        assertEquals("", back.current().caption);
        back.undo();
        save(back);
        assertNull(inFile());
        assertNoPlace(ImageUtils.unredacted(ctx, uri));
        assertEquals("", PhotoHistory.caption(ctx, uri));
    }

    @Test
    public void scramblingAPhotoMovesItSomewhereElse() throws Exception {
        MetadataTool.clean(ctx, uri, true);
        try (InputStream in = ctx.getContentResolver().openInputStream(ImageUtils.unredacted(ctx, uri))) {
            ExifInterface exif = new ExifInterface(in);
            double[] at = exif.getLatLong();
            assertNotNull(at);
            assertTrue(Math.abs(at[0] - 49.25) > 0.001 || Math.abs(at[1] + 123.1) > 0.001);
            assertTrue(!"TestCam".equals(exif.getAttribute(ExifInterface.TAG_MAKE)));
        }
    }

    private void assertNoPlace(Uri from) throws Exception {
        try (InputStream in = ctx.getContentResolver().openInputStream(from)) {
            ExifInterface exif = new ExifInterface(in);
            assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE));
            assertNull(exif.getAttribute(ExifInterface.TAG_MAKE));
        }
    }

    @Test
    public void anEditedPhotoKeepsItsLocationAndCaption() throws Exception {
        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        FilterParams p = new FilterParams();
        p.exposureValue = 40;
        h.push(new EditStep(p.floatState(), p.intState(), null, null, new byte[0], "brighter"));
        int before = pixel();
        save(h);
        assertTrue(before != pixel());
        assertEquals("brighter", inFile());
        try (InputStream in = ctx.getContentResolver().openInputStream(ImageUtils.unredacted(ctx, uri))) {
            ExifInterface exif = new ExifInterface(in);
            assertNotNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE));
            assertEquals("TestCam", exif.getAttribute(ExifInterface.TAG_MAKE));
        }
    }
}
