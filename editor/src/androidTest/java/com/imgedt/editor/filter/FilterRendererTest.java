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

    // --- what each adjustment does, on flat colours ---

    /** The middle and corner pixels of a flat photo after the settings. */
    private static int[] rendered(FilterParams params, int color) {
        FilterRenderer renderer = FilterRenderer.offscreen(params, 64, 48);
        Bitmap flat = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        flat.eraseColor(color);
        renderer.setSourceBitmap(flat);
        renderer.start();
        Bitmap out = renderer.renderToBitmap();
        renderer.release();
        assertNotNull(out);
        return new int[]{out.getPixel(32, 24), out.getPixel(1, 1)};
    }

    private static final int SOMETHING = Color.rgb(150, 100, 60);
    private static final int DARK = Color.rgb(50, 50, 50);
    private static final int LIGHT = Color.rgb(200, 200, 200);

    @Test
    public void untouchedSettingsLeaveThePhotoAlone() {
        int[] out = rendered(new FilterParams(), SOMETHING);
        assertEquals(150, Color.red(out[0]), 2);
        assertEquals(100, Color.green(out[0]), 2);
        assertEquals(60, Color.blue(out[0]), 2);
        assertEquals("no vignette", out[0], out[1]);
    }

    @Test
    public void eachSliderPushesTheWayItsNameSays() {
        FilterParams p = new FilterParams();
        p.exposureValue = 50;
        assertTrue(Color.red(rendered(p, SOMETHING)[0]) > 190);

        p = new FilterParams();
        p.contrastValue = 100;
        assertTrue(Color.red(rendered(p, LIGHT)[0]) > 215);
        assertTrue(Color.red(rendered(p, DARK)[0]) < 35);

        p = new FilterParams();
        p.saturationValue = -100;
        int gray = rendered(p, SOMETHING)[0];
        assertEquals(Color.red(gray), Color.blue(gray), 2);

        p = new FilterParams();
        p.warmthValue = 100;
        int warm = rendered(p, SOMETHING)[0];
        assertTrue(Color.red(warm) > 165 && Color.blue(warm) < 45);

        p = new FilterParams();
        p.shadowsValue = 100;
        assertTrue(Color.red(rendered(p, DARK)[0]) > 80);
        assertEquals("light parts barely move", 200, Color.red(rendered(p, LIGHT)[0]), 5);

        p = new FilterParams();
        p.highlightsValue = -100;
        assertTrue(Color.red(rendered(p, LIGHT)[0]) < 175);
        assertEquals("dark parts barely move", 50, Color.red(rendered(p, DARK)[0]), 5);

        p = new FilterParams();
        p.fadeValue = 100;
        assertTrue("black is lifted", Color.red(rendered(p, Color.BLACK)[0]) > 30);

        p = new FilterParams();
        p.vignetteValue = 100;
        int[] v = rendered(p, LIGHT);
        assertEquals(200, Color.red(v[0]), 3);
        assertTrue("corners darken", Color.red(v[1]) < 90);
    }

    @Test
    public void tintsColourTheirOwnEnd() {
        FilterParams p = new FilterParams();
        p.shadowsTintColor = Color.BLUE;
        int dark = rendered(p, DARK)[0];
        assertTrue(Color.blue(dark) > Color.red(dark) + 40);

        p = new FilterParams();
        p.highlightsTintColor = Color.RED;
        int light = rendered(p, LIGHT)[0];
        assertTrue(Color.red(light) > Color.blue(light) + 40);
    }

    @Test
    public void aRadialBlurKeepsTheMiddleAndSoftensTheEdge() {
        FilterParams p = new FilterParams();
        p.blurType = FilterParams.BLUR_RADIAL;
        FilterRenderer renderer = FilterRenderer.offscreen(p, 64, 48);
        Bitmap stripes = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        for (int x = 0; x < 64; x++) {
            for (int y = 0; y < 48; y++) stripes.setPixel(x, y, x / 2 % 2 == 0 ? Color.BLACK : Color.WHITE);
        }
        renderer.setSourceBitmap(stripes);
        renderer.start();
        Bitmap out = renderer.renderToBitmap();
        renderer.release();
        int middle = Math.abs(Color.red(out.getPixel(32, 24)) - Color.red(out.getPixel(34, 24)));
        int edge = Math.abs(Color.red(out.getPixel(4, 2)) - Color.red(out.getPixel(6, 2)));
        assertTrue("middle stays crisp: " + middle, middle > 200);
        assertTrue("edge is soft: " + edge, edge < 120);
    }
}
