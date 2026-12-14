package com.imgedt.editor.paint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.MotionEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumented tests for PaintView double-buffer, undo stack, and brush logic.
 */
@RunWith(AndroidJUnit4.class)
public class PaintViewTest {

    private PaintView paintView;

    @Before
    public void setUp() {
        paintView = new PaintView(InstrumentationRegistry.getInstrumentation().getTargetContext());
        paintView.init(100, 100);
    }

    @After
    public void tearDown() {
        paintView.recycle();
    }

    @Test
    public void init_createsBitmaps() {
        Bitmap result = paintView.getResult();
        assertNotNull(result);
        assertEquals(100, result.getWidth());
        assertEquals(100, result.getHeight());
        result.recycle();
    }

    @Test
    public void getResult_returnsCanvasCopy() {
        Bitmap result1 = paintView.getResult();
        Bitmap result2 = paintView.getResult();
        assertNotSame(result1, result2);
        result1.recycle();
        result2.recycle();
    }

    @Test
    public void getResult_initiallyTransparent() {
        Bitmap result = paintView.getResult();
        assertEquals(0, result.getPixel(50, 50));
        result.recycle();
    }

    @Test
    public void nothingIsDrawnBeforeAToolIsChosen() {
        paintView.layout(0, 0, 100, 100);
        paintView.setTool(PaintView.TOOL_NONE);
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(0, 0, action, 20 + action * 20, 50, 0);
            paintView.onTouchEvent(e);
            e.recycle();
        }
        assertFalse(paintView.canUndo());
    }

    @Test
    public void canUndo_empty_returnsFalse() {
        assertFalse(paintView.canUndo());
    }

    @Test
    public void undo_restoresPreviousState() {
        // Get original state
        Bitmap before = paintView.getResult();
        int pixelBefore = before.getPixel(50, 50);
        before.recycle();

        // Draw a large visible stroke
        paintView.setBrushColor(Color.RED);
        paintView.setBrushAlpha(1.0f);
        paintView.setBrushSize(40);
        simulateStroke(50, 50, 50, 50);

        assertTrue("Should have undo after stroke", paintView.canUndo());

        // Undo
        paintView.undo();

        // Check that we returned to original state
        Bitmap afterUndo = paintView.getResult();
        int pixelAfterUndo = afterUndo.getPixel(50, 50);
        afterUndo.recycle();

        assertEquals("Pixel should return to original after undo", pixelBefore, pixelAfterUndo);
    }

    @Test
    public void undo_everyStrokeCanBeUndone() {
        // Strokes are kept as vectors, so there is no undo limit
        for (int i = 0; i < 30; i++) {
            simulateStroke(10 + i, 10 + i, 10 + i, 10 + i);
        }
        int undoCount = 0;
        while (paintView.canUndo()) {
            paintView.undo();
            undoCount++;
        }
        assertEquals(30, undoCount);
        assertTrue(paintView.canRedo());
    }

    @Test
    public void brushColor_affectsOutput() {
        paintView.setBrushColor(Color.RED);
        paintView.setBrushAlpha(1.0f);
        paintView.setBrushSize(40);
        simulateStroke(50, 50, 50, 50);

        Bitmap result = paintView.getResult();
        int pixel = result.getPixel(50, 50);
        assertTrue("Should have red component", Color.red(pixel) > 0);
        result.recycle();
    }

    @Test
    public void eraserMode_removesPixels() {
        // First draw something visible
        paintView.setBrushColor(Color.RED);
        paintView.setBrushAlpha(1.0f);
        paintView.setBrushSize(40);
        paintView.setEraser(false);
        simulateStroke(50, 50, 50, 50);

        Bitmap beforeErase = paintView.getResult();
        int alphaBefore = Color.alpha(beforeErase.getPixel(50, 50));
        beforeErase.recycle();
        assertTrue("Should have visible content before erase", alphaBefore > 0);

        // Now erase
        paintView.setEraser(true);
        paintView.setBrushSize(40);
        paintView.setBrushAlpha(1.0f);
        simulateStroke(50, 50, 50, 50);

        Bitmap afterErase = paintView.getResult();
        int alphaAfter = Color.alpha(afterErase.getPixel(50, 50));
        afterErase.recycle();

        assertTrue("Eraser should reduce alpha", alphaAfter < alphaBefore);
    }

    @Test
    public void touchBeforeInit_noCrash() {
        PaintView uninitView = new PaintView(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 50, 50, 0);
        boolean handled = uninitView.onTouchEvent(event);
        assertFalse(handled);
        event.recycle();
    }

    @Test
    public void recycle_clearsState() {
        simulateStroke(50, 50, 60, 60);
        assertTrue(paintView.canUndo());
        paintView.recycle();
        assertFalse(paintView.canUndo());
    }

    private void simulateStroke(float x0, float y0, float x1, float y1) {
        long now = System.currentTimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x0, y0, 0);
        paintView.onTouchEvent(down);
        down.recycle();

        if (x0 != x1 || y0 != y1) {
            MotionEvent move = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, x1, y1, 0);
            paintView.onTouchEvent(move);
            move.recycle();
        }

        MotionEvent up = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, x1, y1, 0);
        paintView.onTouchEvent(up);
        up.recycle();
    }

    @Test
    public void earlierTextComesBackEditableWithoutTouchingTheKeptCopy() {
        DrawOp.Text text = new DrawOp.Text();
        text.text = "Hello";
        text.cx = 50;
        text.cy = 50;
        text.size = 20;
        text.color = Color.RED;
        List<DrawOp> kept = new ArrayList<>();
        kept.add(text);

        paintView.setPhoto(100, 100, null, null, kept);
        assertFalse("reopening is not a change", paintView.hasChanges());
        assertTrue(paintView.canUndo());

        List<DrawOp> ops = paintView.getOps();
        assertEquals(1, ops.size());
        DrawOp.Text again = (DrawOp.Text) ops.get(0);
        assertEquals("Hello", again.text);

        // Change the one inside the view: the kept list stays as it was until Done.
        paintView.undo();
        assertTrue(paintView.hasChanges());
        assertEquals(0, paintView.getOps().size());
        assertEquals(1, kept.size());
        assertEquals("Hello", ((DrawOp.Text) kept.get(0)).text);
    }

    @Test
    public void undoingEverythingStillCountsAsAChange() {
        DrawOp.Stroke s = new DrawOp.Stroke(DrawOp.Stroke.PEN, Color.WHITE, 4f);
        s.add(10, 10);
        s.add(20, 20);
        List<DrawOp> kept = new ArrayList<>();
        kept.add(s);
        paintView.setPhoto(100, 100, null, null, kept);
        paintView.clearAll();
        assertTrue(paintView.hasChanges());
        Bitmap result = paintView.getResult();
        assertEquals(0, Color.alpha(result.getPixel(15, 15)));
    }

    // --- text and stickers by touch ---

    /** A view the size of the photo, so touches are in photo pixels. */
    private DrawOp.Text textInTheMiddle() {
        paintView.layout(0, 0, 1000, 1000);
        paintView.init(1000, 1000);
        DrawOp.Text text = new DrawOp.Text();
        text.text = "Hi";
        text.size = 80;
        text.color = Color.RED;
        paintView.addEntity(text);
        return text;
    }

    private void touch(int action, float... xy) {
        int count = xy.length / 2;
        MotionEvent.PointerProperties[] ids = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] at = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = i;
            at[i] = new MotionEvent.PointerCoords();
            at[i].x = xy[i * 2];
            at[i].y = xy[i * 2 + 1];
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
            action |= 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        }
        MotionEvent e = MotionEvent.obtain(0, 0, action, count, ids, at, 0, 0, 1, 1, 0, 0, 0, 0);
        paintView.onTouchEvent(e);
        e.recycle();
    }

    @Test
    public void twoFingersOutsideTheTextResizeAndTurnIt() {
        DrawOp.Text text = textInTheMiddle();
        touch(MotionEvent.ACTION_DOWN, 300, 500);
        touch(MotionEvent.ACTION_POINTER_DOWN, 300, 500, 700, 500);
        touch(MotionEvent.ACTION_MOVE, 500, 100, 500, 900);
        touch(MotionEvent.ACTION_POINTER_UP, 500, 100, 500, 900);
        touch(MotionEvent.ACTION_UP, 500, 100);
        assertEquals(160, text.size, 1);
        assertEquals(90, text.rotation, 1);
        assertNotNull("still selected", paintView.getSelected());
    }

    @Test
    public void oneFingerOnASideHandleResizesAndTurns() {
        DrawOp.Text text = textInTheMiddle();
        float[] handle = paintView.handles()[1];
        float reach = handle[0] - 500;
        touch(MotionEvent.ACTION_DOWN, handle[0], handle[1]);
        touch(MotionEvent.ACTION_MOVE, 500, 500 + reach * 2);
        touch(MotionEvent.ACTION_UP, 500, 500 + reach * 2);
        assertEquals(160, text.size, 1);
        assertEquals(90, text.rotation, 1);
        assertEquals("not moved", 500, text.cx, 0.5f);
    }

    @Test
    public void aTapOutsideLetsTheTextGo() {
        textInTheMiddle();
        touch(MotionEvent.ACTION_DOWN, 100, 100);
        touch(MotionEvent.ACTION_UP, 100, 100);
        assertNull(paintView.getSelected());
        assertEquals("nothing drawn", 1, paintView.getOps().size());
    }

    @Test
    public void aSecondTapEditsEvenWithAShakyFinger() {
        DrawOp.Text text = textInTheMiddle();
        List<DrawOp.Entity> edited = new ArrayList<>();
        paintView.select(null);
        paintView.setListener(new PaintView.Listener() {
            public void onHistoryChanged() {
            }

            public void onSelectionChanged(DrawOp.Entity selected) {
            }

            public void onEntityTapped(DrawOp.Entity entity) {
                edited.add(entity);
            }
        });
        for (int tap = 0; tap < 2; tap++) {
            touch(MotionEvent.ACTION_DOWN, 500, 500);
            touch(MotionEvent.ACTION_MOVE, 502, 501);
            touch(MotionEvent.ACTION_UP, 502, 501);
        }
        assertEquals(1, edited.size());
        assertEquals("a shake is not a drag", 500, text.cx, 0.01f);
    }

    @Test
    public void textsAndDrawingsAreClearedApart() {
        textInTheMiddle();
        paintView.select(null);
        simulateStroke(100, 100, 200, 200);
        assertTrue(paintView.hasTexts());
        assertTrue(paintView.hasDrawings());

        paintView.clearTexts();
        assertFalse(paintView.hasTexts());
        assertEquals(1, paintView.getOps().size());

        DrawOp.Text text = new DrawOp.Text();
        text.text = "Again";
        paintView.addEntity(text);
        paintView.clearDrawings();
        assertFalse(paintView.hasDrawings());
        assertTrue(paintView.hasTexts());
        assertEquals(1, paintView.getOps().size());
    }

    @Test
    public void clearingDrawingsAlsoDropsOnesFlattenedByACrop() {
        Bitmap flat = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        flat.eraseColor(Color.GREEN);
        paintView.setPhoto(100, 100, null, flat, null);
        assertTrue(paintView.hasDrawings());
        paintView.clearDrawings();
        assertTrue(paintView.droppedFlatDrawings());
        assertTrue(paintView.hasChanges());
        assertEquals(0, Color.alpha(paintView.getResult().getPixel(50, 50)));
    }
}
