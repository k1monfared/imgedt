package com.imgedt.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The layers of an unsaved edit come back after Android closes the app. */
@RunWith(AndroidJUnit4.class)
public class SessionStoreTest {

    private final Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @After
    public void tearDown() {
        SessionStore.clear(ctx);
    }

    @Test
    public void layersComeBackForTheSameEdit() throws Exception {
        Bitmap base = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888);
        base.eraseColor(Color.rgb(200, 40, 40));
        Bitmap overlay = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888);
        overlay.setPixel(10, 10, Color.BLUE);

        SessionStore.write(ctx, "edit-1", base, overlay);
        assertTrue(SessionStore.has(ctx, "edit-1"));

        Bitmap b = SessionStore.readBase(ctx);
        Bitmap o = SessionStore.readOverlay(ctx);
        assertNotNull(b);
        assertNotNull(o);
        assertEquals(80, b.getWidth());
        assertEquals(60, o.getHeight());
        assertTrue(o.isMutable());
        assertEquals(Color.BLUE, o.getPixel(10, 10));
        assertEquals(0, Color.alpha(o.getPixel(50, 50)));
        assertTrue(Math.abs(Color.red(b.getPixel(40, 30)) - 200) < 6);
    }

    @Test
    public void anotherEditsFilesAreNotUsed() throws Exception {
        SessionStore.write(ctx, "edit-1", null, null);
        assertFalse(SessionStore.has(ctx, "edit-2"));
        assertFalse(SessionStore.has(ctx, null));
    }

    @Test
    public void aNullLayerRemovesItsFile() throws Exception {
        Bitmap base = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        SessionStore.write(ctx, "edit-1", base, base);
        SessionStore.write(ctx, "edit-1", null, null);
        assertNull(SessionStore.readBase(ctx));
        assertNull(SessionStore.readOverlay(ctx));
    }

    @Test
    public void clearRemovesEverything() throws Exception {
        SessionStore.write(ctx, "edit-1", Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), null);
        SessionStore.clear(ctx);
        assertFalse(SessionStore.has(ctx, "edit-1"));
        assertNull(SessionStore.readBase(ctx));
    }
}
