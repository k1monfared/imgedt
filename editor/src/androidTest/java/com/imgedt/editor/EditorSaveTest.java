package com.imgedt.editor;

import com.imgedt.editor.tour.Tour;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.widget.EditText;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

/**
 * Editing first: leaving the editor saves over the photo, the photo opens again with
 * its history, and undoing everything puts the photo back byte for byte.
 */
@RunWith(AndroidJUnit4.class)
public class EditorSaveTest {

    private Context ctx;
    private Uri item;
    private byte[] original;

    @Before
    public void setUp() throws Exception {
        assumeTrue(Build.VERSION.SDK_INT >= 29);
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "imgedt_save_" + System.nanoTime() + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ImgEdtTest");
        item = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        assertNotNull(item);
        try (OutputStream os = resolver.openOutputStream(item)) {
            Bitmap b = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.GRAY);
            b.compress(Bitmap.CompressFormat.JPEG, 90, os);
        }
        original = PhotoHistoryTest.read(item);
        PhotoHistory.forget(ctx, item);
        // The tour would take the first Back for itself.
        Tour.markSeen(ctx, Tour.EDITOR);
    }

    @After
    public void tearDown() {
        if (item == null) return;
        PhotoHistory.forget(ctx, item);
        ctx.getContentResolver().delete(item, null, null);
    }

    @Test
    public void backSavesAndUndoLaterPutsTheOriginalBack() throws Exception {
        // 1. Edit and leave with Back: the photo is rewritten, the original kept.
        edit(a -> session().params.exposureValue = 40);
        waitFor(() -> PhotoHistory.has(ctx, item), "the edit was not saved");
        assertFalse("the photo was not replaced", Arrays.equals(original, PhotoHistoryTest.read(item)));
        assertArrayEquals("the kept original changed", original,
                PhotoHistoryTest.read(PhotoHistory.sourceFor(ctx, item)));
        Bitmap saved = ImageUtils.decodeBitmapWithOrientation(ctx.getContentResolver(), item);
        assertEquals("saved at full size", 120, saved.getWidth());
        assertTrue("the adjustment is not in the file", Color.red(saved.getPixel(60, 45)) > 150);

        // 2. Open again: the slider is where it was, and Undo takes the edit back.
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            waitForEditor(scenario);
            assertEquals(40, session().params.exposureValue, 0f);
            scenario.onActivity(a -> call(a, "undo"));
            waitForEditor(scenario);
            assertEquals(0, session().params.exposureValue, 0f);
            scenario.onActivity(EditorActivity::onBackPressed);
        }
        waitFor(() -> !PhotoHistory.has(ctx, item), "the original was not put back");
        assertArrayEquals(original, PhotoHistoryTest.read(item));

        // 3. And it can still be redone.
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            waitForEditor(scenario);
            scenario.onActivity(a -> call(a, "redo"));
            waitForEditor(scenario);
            assertEquals(40, session().params.exposureValue, 0f);
        }
    }

    @Test
    public void aCaptionIsKeptAndWrittenWithoutChangingThePicture() throws Exception {
        edit(a -> ((EditText) getField(a, "captionField")).setText("first snow"));
        waitFor(() -> "first snow".equals(PhotoHistory.caption(ctx, item)), "the caption was not kept");
        waitFor(() -> !PhotoHistory.isPending(ctx, item), "the caption was not written");
        byte[] now = PhotoHistoryTest.read(item);
        assertEquals("first snow", com.imgedt.editor.metadata.Captions.read(now));
        android.graphics.Bitmap before = android.graphics.BitmapFactory.decodeByteArray(original, 0, original.length);
        assertTrue(before.sameAs(android.graphics.BitmapFactory.decodeByteArray(now, 0, now.length)));
        assertFalse(PhotoHistory.has(ctx, item));
    }

    @Test
    public void anotherAppsPhotoGetsACopy() throws Exception {
        Intent copyOnly = intent().putExtra(EditorActivity.EXTRA_COPY_ONLY, true);
        final Uri[] made = new Uri[1];
        SaveQueue.Listener listener = new SaveQueue.Listener() {
            @Override
            public void onMoved(Uri from, Uri to) {
                made[0] = to;
            }
        };
        SaveQueue.addListener(listener);
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(copyOnly)) {
            waitForEditor(scenario);
            scenario.onActivity(a -> {
                session().params.contrastValue = 30;
                call(a, "commit");
                a.onBackPressed();
            });
            waitFor(() -> made[0] != null, "no copy was made");
        } finally {
            SaveQueue.removeListener(listener);
        }
        try {
            assertArrayEquals("the shared photo changed", original, PhotoHistoryTest.read(item));
            assertTrue(name(made[0]), name(made[0]).equals(name(item).replace(".jpg", "-e1.jpg")));
            assertTrue(PhotoHistory.has(ctx, made[0]));
        } finally {
            PhotoHistory.forget(ctx, made[0]);
            ctx.getContentResolver().delete(made[0], null, null);
        }
    }

    @Test
    public void onTheFirstOpenBackEndsTheTourAndTheEditorStays() {
        Tour.reset(ctx);
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            waitForEditor(scenario);
            scenario.onActivity(EditorActivity::onBackPressed);
            assertTrue(Tour.seen(ctx, Tour.EDITOR));
            scenario.onActivity(a -> assertFalse(a.isFinishing()));
        }
    }

    // ------------------------------------------------------------ helpers

    private interface Change {
        void on(EditorActivity a);
    }

    /** Opens the photo, makes a change and leaves with Back. */
    private void edit(Change change) {
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            waitForEditor(scenario);
            scenario.onActivity(a -> {
                change.on(a);
                call(a, "commit");
                a.onBackPressed();
            });
            waitFor(() -> scenario.getState() == Lifecycle.State.DESTROYED, "the editor didn't close");
        }
    }

    private String name(Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri,
                new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            assertTrue(c.moveToFirst());
            return c.getString(0);
        }
    }

    private static EditSession session() {
        return EditSession.get();
    }

    private Intent intent() {
        Intent i = new Intent(ctx, EditorActivity.class);
        i.putExtra(EditorActivity.EXTRA_IMAGE_URI, item);
        return i;
    }

    /** Waits until the photo is loaded and the preview renderer runs. */
    private static EditSession waitForEditor(ActivityScenario<EditorActivity> scenario) {
        final EditSession[] s = new EditSession[1];
        waitFor(() -> {
            final boolean[] ready = new boolean[1];
            scenario.onActivity(a -> {
                EditSession cur = EditSession.get();
                boolean busy = (Boolean) getField(a, "busy");
                ready[0] = cur != null && cur.base != null && getField(a, "renderer") != null && !busy;
                s[0] = cur;
            });
            return ready[0];
        }, "the editor never became ready");
        return s[0];
    }

    interface Check {
        boolean ok();
    }

    private static void waitFor(Check check, String message) {
        long end = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < end) {
            if (check.ok()) return;
            SystemClock.sleep(100);
        }
        assertTrue(message, false);
    }

    static Object getField(Object o, String name) {
        try {
            Field f = EditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static void call(Object o, String name) {
        try {
            Method m = EditorActivity.class.getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(o);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
