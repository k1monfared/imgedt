package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;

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
 * its edit still adjustable, and Original puts the photo back byte for byte.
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
    }

    @After
    public void tearDown() {
        if (item == null) return;
        PhotoHistory.forget(ctx, item);
        ctx.getContentResolver().delete(item, null, null);
    }

    @Test
    public void backSavesOverTheOriginalAndOriginalPutsItBack() throws Exception {
        // 1. Edit and leave with Back: the photo is replaced, the original kept.
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            EditSession session = waitForEditor(scenario);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> session.params.exposureValue = 40);
            scenario.onActivity(a -> {
                setField(a, "unsaved", true);
                a.onBackPressed();
            });
            waitFor(() -> scenario.getState() == Lifecycle.State.DESTROYED, "the editor didn't close after saving");
        }
        assertFalse("the photo was not replaced", Arrays.equals(original, PhotoHistoryTest.read(item)));
        assertTrue("no history kept", PhotoHistory.has(ctx, item));
        assertArrayEquals("the kept original changed", original,
                PhotoHistoryTest.read(PhotoHistory.originalUri(ctx, item)));

        // 2. Open it again: the slider is where it was, on top of the original.
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            EditSession session = waitForEditor(scenario);
            assertEquals(40, session.params.exposureValue, 0f);
            final boolean[] history = new boolean[1];
            scenario.onActivity(a -> history[0] = (Boolean) getField(a, "hasHistory"));
            assertTrue(history[0]);

            // 3. Original: the photo goes back as it was, and the history is dropped.
            scenario.onActivity(a -> call(a, "revertToOriginal", false));
            waitFor(() -> !PhotoHistory.has(ctx, item), "the history was not dropped");
            EditSession reloaded = waitForEditor(scenario);
            assertEquals(0, reloaded.params.exposureValue, 0f);
        }
        assertArrayEquals("the photo is not the original again", original, PhotoHistoryTest.read(item));
    }

    @Test
    public void takingEveryEditBackRestoresTheOriginal() throws Exception {
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            EditSession session = waitForEditor(scenario);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> session.params.contrastValue = 25);
            scenario.onActivity(a -> {
                setField(a, "unsaved", true);
                a.onBackPressed();
            });
            waitFor(() -> scenario.getState() == Lifecycle.State.DESTROYED, "the editor didn't close");
        }
        assertTrue(PhotoHistory.has(ctx, item));
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent())) {
            EditSession session = waitForEditor(scenario);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> session.params.contrastValue = 0);
            scenario.onActivity(a -> {
                setField(a, "unsaved", true);
                a.onBackPressed();
            });
            waitFor(() -> scenario.getState() == Lifecycle.State.DESTROYED, "the editor didn't close");
        }
        assertFalse(PhotoHistory.has(ctx, item));
        assertArrayEquals(original, PhotoHistoryTest.read(item));
    }

    // ------------------------------------------------------------ helpers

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

    static void setField(Object o, String name, Object value) {
        try {
            Field f = EditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(o, value);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static void call(Object o, String name, boolean arg) {
        try {
            Method m = EditorActivity.class.getDeclaredMethod(name, boolean.class);
            m.setAccessible(true);
            m.invoke(o, arg);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
