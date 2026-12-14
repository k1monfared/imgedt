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
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;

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
    public void stepsAndLayersComeBack() throws Exception {
        PhotoHistory.begin(ctx, uri, false);
        String layer = PhotoHistory.newLayerName(true);
        Bitmap drawn = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888);
        drawn.setPixel(3, 4, Color.RED);
        PhotoHistory.writeLayer(ctx, uri, layer, drawn);
        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        FilterParams p = new FilterParams();
        p.exposureValue = 42;
        h.push(new EditStep(p.floatState(), p.intState(), null, layer, new byte[0], "at the lake"));
        PhotoHistory.store(ctx, uri, h);

        EditHistory back = PhotoHistory.load(ctx, uri);
        assertNotNull(back);
        assertEquals(2, back.size());
        assertEquals("at the lake", back.current().caption);
        assertEquals("at the lake", PhotoHistory.caption(ctx, uri));
        assertTrue(PhotoHistory.isPending(ctx, uri));
        Bitmap read = PhotoHistory.readLayer(ctx, uri, back.current().drawingBase);
        assertTrue(read.isMutable());
        assertEquals(Color.RED, read.getPixel(3, 4));

        // A layer no step points to any more is removed.
        back.undo();
        back.push(PhotoHistory.untouched("only words"));
        PhotoHistory.store(ctx, uri, back);
        assertNull(PhotoHistory.readLayer(ctx, uri, layer));
        assertTrue("the caption goes into the photo too", PhotoHistory.isPending(ctx, uri));
    }

    @Test
    public void historyIsDroppedWhenAnotherAppChangesThePhoto() throws Exception {
        PhotoHistory.begin(ctx, uri, false);
        PhotoHistory.store(ctx, uri, new EditHistory(PhotoHistory.untouched("mine")));
        assertNotNull(PhotoHistory.load(ctx, uri));
        writeJpeg(photo, Color.YELLOW);
        assertNull(PhotoHistory.load(ctx, uri));
        assertEquals("", PhotoHistory.caption(ctx, uri));
    }

    @Test
    public void forgettingTheOriginalKeepsTheCaption() throws Exception {
        PhotoHistory.begin(ctx, uri, false);
        PhotoHistory.keepOriginal(ctx, uri, uri);
        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        h.push(PhotoHistory.untouched("stays"));
        PhotoHistory.store(ctx, uri, h);

        PhotoHistory.forgetOriginal(ctx, uri);

        EditHistory back = PhotoHistory.load(ctx, uri);
        assertEquals(1, back.size());
        assertEquals("stays", back.current().caption);
        assertFalse(PhotoHistory.originalFile(ctx, uri).isFile());
        assertEquals(uri, PhotoHistory.sourceFor(ctx, uri));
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
            PhotoWriter.Result r = PhotoWriter.writeOver(ctx, edited, uri, true);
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
            PhotoWriter.Result r = PhotoWriter.writeOver(ctx, edited, item, true);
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
