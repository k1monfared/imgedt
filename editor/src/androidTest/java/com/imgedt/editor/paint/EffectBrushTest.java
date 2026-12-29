package com.imgedt.editor.paint;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The blur and censor brushes, and zooming while drawing. */
@RunWith(AndroidJUnit4.class)
public class EffectBrushTest {

    /** Black and white columns, two pixels each: any blur turns them gray. */
    private static Bitmap stripes(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int x = 0; x < w; x++) {
            int c = (x / 2) % 2 == 0 ? Color.BLACK : Color.WHITE;
            for (int y = 0; y < h; y++) b.setPixel(x, y, c);
        }
        return b;
    }

    private static DrawOp.Stroke across(int brush, float y, float width, float length) {
        DrawOp.Stroke s = new DrawOp.Stroke(brush, Color.WHITE, width);
        for (float x = 0; x <= length; x += 4) s.add(x, y);
        return s;
    }

    private static boolean gray(int c) {
        int r = Color.red(c);
        return r > 40 && r < 215;
    }

    @Test
    public void nothingToDoLeavesThePhoto() {
        Bitmap base = stripes(64, 64);
        List<DrawOp> ops = new ArrayList<>();
        ops.add(across(DrawOp.Stroke.PEN, 10, 6, 60));
        assertSame(base, EffectBrush.apply(base, ops));
    }

    @Test
    public void blurTurnsStripesGrayOnlyWhereItPasses() {
        Bitmap base = stripes(400, 400);
        List<DrawOp> ops = new ArrayList<>();
        ops.add(across(DrawOp.Stroke.BLUR, 100, 40, 400));
        Bitmap out = EffectBrush.apply(base, ops);
        assertNotSame(base, out);
        assertTrue(gray(out.getPixel(201, 100)));
        // Far from the stroke the photo is as it was.
        assertEquals(base.getPixel(201, 300), out.getPixel(201, 300));
        // And the photo it came from is untouched.
        assertEquals(Color.WHITE, base.getPixel(2, 100));
    }

    @Test
    public void censorMakesSquaresOfOneColor() {
        Bitmap base = stripes(400, 400);
        List<DrawOp> ops = new ArrayList<>();
        ops.add(across(DrawOp.Stroke.CENSOR, 200, 80, 400));
        Bitmap out = EffectBrush.apply(base, ops);
        float cell = EffectBrush.cellSize(400, 400);
        // Inside one square, neighbors that were black and white now match.
        int x = (int) (cell * 4 + 2), y = (int) (cell * 20 + 2);
        assertEquals(out.getPixel(x, y), out.getPixel(x + 2, y));
        assertNotEquals(base.getPixel(x, y), base.getPixel(x + 2, y));
    }

    @Test
    public void anEraserAfterwardsBringsThePhotoBack() {
        Bitmap base = stripes(400, 400);
        List<DrawOp> ops = new ArrayList<>();
        ops.add(across(DrawOp.Stroke.BLUR, 100, 40, 400));
        ops.add(across(DrawOp.Stroke.ERASER, 100, 60, 400));
        Bitmap out = EffectBrush.apply(base, ops);
        assertEquals(base.getPixel(201, 100), out.getPixel(201, 100));
    }

    @Test
    public void effectsLeaveTheDrawingsAlone() {
        List<DrawOp> ops = new ArrayList<>();
        ops.add(across(DrawOp.Stroke.PEN, 10, 6, 60));
        ops.add(across(DrawOp.Stroke.CENSOR, 10, 6, 60));
        assertTrue(EffectBrush.any(ops));
        assertEquals(1, EffectBrush.withoutEffects(ops).size());
    }

    @Test
    public void twoFingersZoomTheDrawingAndBack() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            PaintView view = new PaintView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            view.init(1000, 1000);
            view.measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 500, 500);
            long t = SystemClock.uptimeMillis();
            view.onTouchEvent(event(t, MotionEvent.ACTION_DOWN, 200, 250));
            view.onTouchEvent(two(t, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 200, 300));
            view.onTouchEvent(two(t, MotionEvent.ACTION_MOVE, 100, 400));
            assertTrue(view.getZoom() > 1.9f);
            assertTrue(view.getOps().isEmpty()); // zooming draws nothing
            view.onTouchEvent(two(t, MotionEvent.ACTION_MOVE, 196, 304));
            view.onTouchEvent(two(t, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 196, 304));
            view.onTouchEvent(event(t, MotionEvent.ACTION_UP, 195, 250));
            // Nearly all the way out goes all the way.
            assertEquals(1f, view.getZoom(), 0f);
            view.recycle();
        });
    }

    private static MotionEvent event(long t, int action, float x, float y) {
        return MotionEvent.obtain(t, t, action, x, y, 0);
    }

    /** Two fingers on a line across the middle, {@code left} and {@code right} apart. */
    private static MotionEvent two(long t, int action, float left, float right) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = i == 0 ? left : right;
            coords[i].y = 250;
            coords[i].pressure = 1;
            coords[i].size = 1;
        }
        return MotionEvent.obtain(t, t, action, 2, props, coords, 0, 0, 1, 1, 0, 0, 0, 0);
    }
}
