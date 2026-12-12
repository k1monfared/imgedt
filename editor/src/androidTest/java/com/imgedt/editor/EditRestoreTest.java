package com.imgedt.editor;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Simulates Android closing the app while the editor is in the background:
 * the in-memory edit is dropped, then the editor is recreated from its saved state.
 */
@RunWith(AndroidJUnit4.class)
public class EditRestoreTest {

    @Test
    public void slidersAndDrawingsComeBackAfterTheAppIsClosed() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File photo = File.createTempFile("restore_", ".jpg", ctx.getCacheDir());
        Bitmap src = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888);
        src.eraseColor(Color.GRAY);
        try (FileOutputStream fos = new FileOutputStream(photo)) {
            src.compress(Bitmap.CompressFormat.JPEG, 90, fos);
        }

        Intent intent = new Intent(ctx, EditorActivity.class);
        intent.putExtra(EditorActivity.EXTRA_IMAGE_URI, Uri.fromFile(photo));
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent)) {
            EditSession session = waitForSession();
            assertNotNull("the photo never opened", session);

            Bitmap overlay = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888);
            overlay.setPixel(5, 5, Color.GREEN);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                session.params.exposureValue = 30;
                session.setOverlay(overlay);
            });

            // To the background: the drawings are written to the cache.
            scenario.moveToState(Lifecycle.State.CREATED);
            SystemClock.sleep(1500);

            // Android drops the process's memory, then brings the editor back.
            InstrumentationRegistry.getInstrumentation().runOnMainSync(EditSession::end);
            scenario.recreate();

            EditSession restored = waitForSession();
            assertNotNull("the edit was not rebuilt", restored);
            assertEquals(30, restored.params.exposureValue, 0f);
            assertNotNull("the drawings were lost", restored.overlay);
            assertEquals(Color.GREEN, restored.overlay.getPixel(5, 5));
            assertEquals(120, restored.base.getWidth());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            photo.delete();
        }
    }

    private static EditSession waitForSession() {
        long end = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < end) {
            final EditSession[] s = new EditSession[1];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> s[0] = EditSession.get());
            if (s[0] != null && s[0].base != null) return s[0];
            SystemClock.sleep(100);
        }
        assertTrue("timed out waiting for the editor", false);
        return null;
    }
}
