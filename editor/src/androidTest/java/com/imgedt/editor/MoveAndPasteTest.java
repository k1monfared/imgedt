package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditSettings;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.filter.FilterParams;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

/** Moving photos between folders and pasting edits onto several. */
@RunWith(AndroidJUnit4.class)
public class MoveAndPasteTest {

    private Context ctx;
    private final List<Uri> made = new ArrayList<>();
    private final String name = "imgedt_move_" + System.nanoTime() + ".jpg";

    @Before
    public void setUp() {
        assumeTrue(Build.VERSION.SDK_INT >= 29);
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @After
    public void tearDown() {
        for (Uri u : made) {
            PhotoHistory.forget(ctx, u);
            ctx.getContentResolver().delete(u, null, null);
        }
    }

    private Uri photo(String folder) throws Exception {
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder);
        Uri item = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        assertNotNull(item);
        made.add(item);
        try (OutputStream os = resolver.openOutputStream(item)) {
            Bitmap b = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.GRAY);
            b.compress(Bitmap.CompressFormat.JPEG, 90, os);
        }
        PhotoHistory.forget(ctx, item);
        return item;
    }

    private String[] where(Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{
                MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME},
                null, null, null)) {
            assertTrue(c != null && c.moveToFirst());
            return new String[]{c.getString(0), c.getString(1)};
        }
    }

    private static EditClipboard.Clip brighter(Context ctx) {
        FilterParams p = new FilterParams();
        p.exposureValue = 40;
        EditStep step = new EditStep(p.floatState(), p.intState(), null, null, new byte[0], "");
        EditClipboard.copy(ctx, step, Arrays.asList(EditSettings.byId("exposure")));
        return EditClipboard.get(ctx);
    }

    @Test
    public void aMovedPhotoKeepsItsAddressAndHistoryAndNamesDoNotClash() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        Uri b = photo("Pictures/ImgEdtTest/Other/");
        EditHistory h = new EditHistory(PhotoHistory.untouched("a caption"));
        PhotoHistory.begin(ctx, a, false);
        PhotoHistory.store(ctx, a, h);

        CountDownLatch done = new CountDownLatch(1);
        int[] counts = new int[2];
        Mover.move(ctx, Arrays.asList(a, b), "Pictures/ImgEdtTest/Album/", (moved, failed) -> {
            counts[0] = moved;
            counts[1] = failed;
            done.countDown();
        });
        assertTrue(done.await(20, TimeUnit.SECONDS));

        assertArrayEquals(new int[]{2, 0}, counts);
        assertArrayEquals(new String[]{"Pictures/ImgEdtTest/Album/", name}, where(a));
        assertArrayEquals(new String[]{"Pictures/ImgEdtTest/Album/", name.replace(".jpg", " (1).jpg")}, where(b));
        assertNotNull(PhotoHistory.load(ctx, a));
        assertEquals("a caption", PhotoHistory.caption(ctx, a));
    }

    @Test
    public void pastedEditsGoIntoEachPhotoAsOneStep() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        Uri b = photo("Pictures/ImgEdtTest/Other/");
        List<Paster.Change> changes = paste(a, b);

        assertEquals(2, changes.size());
        for (Uri u : Arrays.asList(a, b)) {
            EditHistory h = PhotoHistory.load(ctx, u);
            assertNotNull(h);
            assertEquals(2, h.size());
            Bitmap saved = ImageUtils.decodeBitmapWithOrientation(ctx.getContentResolver(), u);
            assertTrue("not brighter", Color.red(saved.getPixel(60, 45)) > 150);
        }
    }

    @Test
    public void aPasteCanBeUndoneAndRedoneOnAllOfThem() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        Uri b = photo("Pictures/ImgEdtTest/Other/");
        List<Paster.Change> changes = paste(a, b);

        List<Paster.Change> undone = step(changes, false);
        assertEquals(2, undone.size());
        for (Uri u : Arrays.asList(a, b)) assertTrue("still brighter", red(u) < 140);

        assertEquals(2, step(undone, true).size());
        for (Uri u : Arrays.asList(a, b)) assertTrue("not brighter again", red(u) > 150);
    }

    @Test
    public void undoingAPasteLeavesAPhotoEditedSinceThenAlone() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        Uri b = photo("Pictures/ImgEdtTest/Other/");
        List<Paster.Change> changes = paste(a, b);
        EditHistory h = PhotoHistory.load(ctx, b);
        assertNotNull(h);
        h.push(h.current().withCaption("mine"));
        PhotoHistory.store(ctx, b, h);

        List<Paster.Change> undone = step(changes, false);

        assertEquals(1, undone.size());
        assertEquals(a, undone.get(0).uri);
        assertEquals("mine", PhotoHistory.load(ctx, b).current().caption);
        assertEquals(3, PhotoHistory.load(ctx, b).size());
    }

    @Test
    public void anEmptiedOriginalIsNeverWrittenOverThePhoto() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        List<Paster.Change> changes = paste(a);
        // What a phone that lost power just after an edit can be left with.
        new FileOutputStream(PhotoHistory.originalFile(ctx, a)).close();

        step(changes, false);

        assertTrue("the photo was destroyed", red(a) > 100);
    }

    @Test
    public void afterLosingItsOriginalAPhotoCanBeEditedAgain() throws Exception {
        Uri a = photo("Pictures/ImgEdtTest/");
        paste(a);
        new FileOutputStream(PhotoHistory.originalFile(ctx, a)).close();
        new FileOutputStream(new File(PhotoHistory.dir(ctx, a), "steps")).close();

        FilterParams p = new FilterParams();
        p.exposureValue = -60;
        EditClipboard.copy(ctx, new EditStep(p.floatState(), p.intState(), null, null, new byte[0], ""),
                Arrays.asList(EditSettings.byId("exposure")));
        CountDownLatch done = new CountDownLatch(1);
        Paster.paste(ctx, Arrays.asList(a), EditClipboard.get(ctx), (moved, failed) -> done.countDown());
        assertTrue(done.await(40, TimeUnit.SECONDS));

        assertTrue("the new edit isn't in the photo", red(a) < 150);
        assertTrue(PhotoHistory.originalFile(ctx, a).length() > 0);
    }

    private List<Paster.Change> paste(Uri... photos) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        List<Paster.Change> out = new ArrayList<>();
        Paster.paste(ctx, Arrays.asList(photos), brighter(ctx), (changes, failed) -> {
            assertEquals(0, failed);
            out.addAll(changes);
            done.countDown();
        });
        assertTrue(done.await(40, TimeUnit.SECONDS));
        return out;
    }

    private List<Paster.Change> step(List<Paster.Change> changes, boolean redo) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        List<Paster.Change> out = new ArrayList<>();
        Paster.step(ctx, changes, redo, (moved, failed) -> {
            assertEquals(0, failed);
            out.addAll(moved);
            done.countDown();
        });
        assertTrue(done.await(40, TimeUnit.SECONDS));
        return out;
    }

    private int red(Uri uri) throws Exception {
        return Color.red(ImageUtils.decodeBitmapWithOrientation(ctx.getContentResolver(), uri).getPixel(60, 45));
    }
}
