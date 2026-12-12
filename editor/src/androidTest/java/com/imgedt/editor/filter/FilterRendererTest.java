package com.imgedt.editor.filter;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class FilterRendererTest {

    @Test
    public void renderToBitmap_notInitialized_returnsNull() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = new FilterRenderer(null, params);
        assertNull(renderer.renderToBitmap());
    }

    @Test
    public void renderToBitmap_noSourceBitmap_returnsNull() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = new FilterRenderer(null, params);
        assertNull(renderer.renderToBitmap());
    }

    @Test
    public void releaseBeforeStart_noCrash() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = new FilterRenderer(null, params);
        renderer.release();
    }

    @Test
    public void requestRender_beforeStart_noCrash() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = new FilterRenderer(null, params);
        renderer.requestRender();
    }

    @Test
    public void setSourceBitmap_beforeStart_noCrash() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = new FilterRenderer(null, params);
        Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        renderer.setSourceBitmap(bitmap);
        bitmap.recycle();
    }

    /** Red on the top half, blue on the bottom half, a green square in the top-left corner. */
    private static Bitmap markerBitmap(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setColor(Color.RED);
        c.drawRect(0, 0, w, h / 2f, p);
        p.setColor(Color.BLUE);
        c.drawRect(0, h / 2f, w, h, p);
        p.setColor(Color.GREEN);
        c.drawRect(0, 0, w / 4f, h / 4f, p);
        return b;
    }

    private static void assertUpright(Bitmap out) {
        int w = out.getWidth(), h = out.getHeight();
        int topLeft = out.getPixel(w / 8, h / 8);
        int topRight = out.getPixel(w * 7 / 8, h / 8);
        int bottom = out.getPixel(w / 2, h * 7 / 8);
        assertTrue("top-left should be green, was " + Integer.toHexString(topLeft),
                Color.green(topLeft) > 200 && Color.red(topLeft) < 60);
        assertTrue("top-right should be red, was " + Integer.toHexString(topRight),
                Color.red(topRight) > 200 && Color.blue(topRight) < 60);
        assertTrue("bottom should be blue, was " + Integer.toHexString(bottom),
                Color.blue(bottom) > 200 && Color.red(bottom) < 60);
    }

    @Test
    public void export_isUprightAndFullSize() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = FilterRenderer.offscreen(params, 64, 48);
        renderer.setSourceBitmap(markerBitmap(320, 240));
        renderer.start();
        Bitmap out = renderer.renderToBitmap();
        renderer.release();
        assertNotNull(out);
        assertEquals(320, out.getWidth());
        assertEquals(240, out.getHeight());
        assertUpright(out);
    }

    @Test
    public void preview_isUpright() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = FilterRenderer.offscreen(params, 64, 48);
        renderer.setSourceBitmap(markerBitmap(320, 240));
        renderer.start();
        Bitmap shown = renderer.readPreviewPixels();
        renderer.release();
        assertNotNull(shown);
        assertUpright(shown);
    }

    @Test
    public void export_drawsOverlayOnTop() {
        FilterParams params = new FilterParams();
        FilterRenderer renderer = FilterRenderer.offscreen(params, 64, 48);
        renderer.setSourceBitmap(markerBitmap(320, 240));
        Bitmap overlay = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888);
        new Canvas(overlay).drawColor(Color.WHITE);
        renderer.setOverlayBitmap(overlay);
        renderer.start();
        Bitmap out = renderer.renderToBitmap();
        renderer.release();
        assertNotNull(out);
        int c = out.getPixel(160, 200);
        assertTrue("overlay should cover the photo, was " + Integer.toHexString(c),
                Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240);
    }
}
