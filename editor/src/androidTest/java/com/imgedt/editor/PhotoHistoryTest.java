package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.imgedt.editor.filter.FilterParams;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

/** Keeping a photo's original and its edit when the editor saves over it. */
@RunWith(AndroidJUnit4.class)
public class PhotoHistoryTest {

    private Context ctx;
    private File photo;
    private Uri uri;

    @Before
    public void setUp() throws Exception {
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        photo = File.createTempFile("history_", ".jpg", ctx.getCacheDir());
        writeJpeg(photo, Color.GRAY);
        uri = Uri.fromFile(photo);
        PhotoHistory.forget(ctx, uri);
    }

    @After
    public void tearDown() {
        PhotoHistory.forget(ctx, uri);
        //noinspection ResultOfMethodCallIgnored
        photo.delete();
    }

    @Test
    public void theOriginalIsKeptOnceAndNeverReplaced() throws Exception {
        byte[] before = read(uri);
        assertTrue(PhotoHistory.keepOriginal(ctx, uri));
        writeJpeg(photo, Color.RED);
        assertFalse("a second save must keep the first original", PhotoHistory.keepOriginal(ctx, uri));
        assertArrayEquals(before, read(PhotoHistory.originalUri(ctx, uri)));
    }

    @Test
    public void theEditComesBack() throws Exception {
        PhotoHistory.keepOriginal(ctx, uri);
        FilterParams p = new FilterParams();
        p.exposureValue = 42;
        p.shadowsTintColor = 0xFF00FF00;
        Bitmap cropped = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888);
        cropped.eraseColor(Color.BLUE);
        Bitmap overlay = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888);
        overlay.setPixel(3, 4, Color.RED);
        PhotoHistory.writeState(ctx, uri, p, cropped, overlay);

        PhotoHistory.State s = PhotoHistory.readState(ctx, uri);
        assertNotNull(s);
        FilterParams back = new FilterParams();
        back.restoreState(s.floats, s.ints);
        assertEquals(42, back.exposureValue, 0f);
        assertEquals(0xFF00FF00, back.shadowsTintColor);
        assertNotNull(s.base);
        assertEquals(30, s.base.getWidth());
        assertNotNull(s.overlay);
        assertTrue(s.overlay.isMutable());
        assertEquals(Color.RED, s.overlay.getPixel(3, 4));

        // Saving again without a crop or drawings drops those layers.
        PhotoHistory.writeState(ctx, uri, p, null, null);
        s = PhotoHistory.readState(ctx, uri);
        assertNull(s.base);
        assertNull(s.overlay);
    }

    @Test
    public void historyCountsOnlyWhileThePhotoIsWhatWasWritten() throws Exception {
        PhotoHistory.keepOriginal(ctx, uri);
        assertFalse("no save recorded yet", PhotoHistory.has(ctx, uri));
        writeJpeg(photo, Color.RED);
        PhotoHistory.recordWritten(ctx, uri, PhotoHistory.fingerprint(photo));
        assertTrue(PhotoHistory.has(ctx, uri));
        assertTrue(PhotoHistory.keys(ctx).contains(PhotoHistory.keyFor(uri)));
        assertTrue(PhotoHistory.matches(ctx, uri, PhotoHistory.fingerprint(ctx.getContentResolver(), uri)));

        writeJpeg(photo, Color.YELLOW); // another app changes the photo
        assertFalse(PhotoHistory.matches(ctx, uri, PhotoHistory.fingerprint(ctx.getContentResolver(), uri)));
        assertFalse(PhotoHistory.matches(ctx, uri, null));

        PhotoHistory.forget(ctx, uri);
        assertFalse(PhotoHistory.has(ctx, uri));
        assertNull(PhotoHistory.originalUri(ctx, uri));
        assertFalse(PhotoHistory.keys(ctx).contains(PhotoHistory.keyFor(uri)));
    }

    @Test
    public void keysAreStableAndDiffer() {
        Uri a = Uri.parse("content://media/external/images/media/12");
        Uri b = Uri.parse("content://media/external/images/media/13");
        assertEquals(PhotoHistory.keyFor(a), PhotoHistory.keyFor(Uri.parse(a.toString())));
        assertFalse(PhotoHistory.keyFor(a).equals(PhotoHistory.keyFor(b)));
        assertEquals(24, PhotoHistory.keyFor(a).length());
    }

    @Test
    public void writeOverReplacesTheBytes() throws Exception {
        File edited = File.createTempFile("edited_", ".jpg", ctx.getCacheDir());
        try {
            writeJpeg(edited, Color.GREEN);
            PhotoWriter.Result r = PhotoWriter.writeOver(ctx, edited, uri);
            assertTrue(r.written);
            assertArrayEquals(read(Uri.fromFile(edited)), read(uri));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            edited.delete();
        }
    }

    @Test
    public void aPhotoTheAppMadeIsReplacedInTheMediaStore() throws Exception {
        assumeTrue(Build.VERSION.SDK_INT >= 29);
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "imgedt_test_" + System.nanoTime() + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ImgEdtTest");
        Uri item = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        assertNotNull(item);
        File edited = File.createTempFile("edited_", ".jpg", ctx.getCacheDir());
        try {
            try (OutputStream os = resolver.openOutputStream(item)) {
                Bitmap b = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.GRAY);
                b.compress(Bitmap.CompressFormat.JPEG, 90, os);
            }
            assertEquals(Bitmap.CompressFormat.JPEG, PhotoWriter.formatFor(resolver.getType(item)));
            writeJpeg(edited, Color.MAGENTA);
            PhotoWriter.Result r = PhotoWriter.writeOver(ctx, edited, item);
            assertTrue("own photo should be written without asking", r.written);
            assertArrayEquals(read(Uri.fromFile(edited)), read(item));
        } finally {
            resolver.delete(item, null, null);
            //noinspection ResultOfMethodCallIgnored
            edited.delete();
        }
    }

    // ------------------------------------------------------------ helpers

    static void writeJpeg(File f, int color) throws Exception {
        Bitmap b = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888);
        b.eraseColor(color);
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
    }

    static byte[] read(Uri u) throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
