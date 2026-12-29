package com.imgedt.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.paint.DrawOp;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory state of the photo being edited, shared between the editor screens.
 *
 * Keeping the bitmaps in memory (instead of passing JPEG files between screens)
 * avoids recompressing the photo after every crop or drawing step.
 *
 * The photo is kept in two layers:
 * <ul>
 *   <li>{@link #base}: the photo pixels (after crop/rotate). Adjustments and blur apply to it.</li>
 *   <li>{@link #overlay}: drawings, shapes, text and stickers (transparent, same size as base).
 *       It is drawn on top after adjustments, so adjustments never recolor drawings.</li>
 * </ul>
 */
public final class EditSession {

    private static EditSession current;

    public Bitmap base;
    /** May be null when nothing has been drawn. */
    public Bitmap overlay;
    /**
     * The part of {@link #overlay} that can no longer be edited: drawings that went
     * through a crop. Null when there is none.
     */
    public Bitmap drawingBase;
    /**
     * What was drawn on top of {@link #drawingBase}, kept as operations so shapes,
     * text and stickers stay editable when the Draw screen opens again.
     */
    public List<DrawOp> drawOps = new ArrayList<>();
    /** Adjustments, tint, curves and blur. */
    public final FilterParams params = new FilterParams();
    /**
     * Preview of the photo with adjustments and overlay applied, for screens that
     * show the photo but don't render it with OpenGL (crop, draw). Transient.
     */
    public Bitmap preview;
    /** Preview with adjustments but without the overlay (background for drawing). */
    public Bitmap previewNoOverlay;
    /**
     * For the crop screen of a photo already cropped: the untouched photo, and a
     * screen-sized picture of it with the adjustments, so it can be cropped afresh.
     */
    public Bitmap original, originalPreview;
    /** True when there are edits that have not been saved or shared. */
    public boolean dirty;
    /** True once crop or rotate replaced the photo pixels. */
    public boolean baseEdited;
    /** Goes up each time the base or the overlay changes, so unchanged layers aren't written again. */
    public int version;
    /** The history layer files holding {@link #base} (when cropped) and {@link #drawingBase}. */
    public String baseName;
    public String drawingBaseName;

    public static synchronized EditSession get() {
        return current;
    }

    public static synchronized EditSession start(Bitmap base) {
        if (current != null) current.release();
        current = new EditSession();
        current.base = base;
        return current;
    }

    public static synchronized void end() {
        if (current != null) current.release();
        current = null;
    }

    // Old bitmaps are dropped rather than recycled: a screen that is closing may
    // still draw them once during its exit animation. The garbage collector frees them.

    public void setBase(Bitmap newBase) {
        base = newBase;
        baseEdited = true;
        baseName = null;
        version++;
    }

    /**
     * Replaces the drawing layer with a flat bitmap, as crop does. The drawings in it
     * can no longer be edited one by one, because their positions changed.
     */
    public void setOverlay(Bitmap newOverlay) {
        overlay = newOverlay;
        drawingBase = newOverlay;
        drawingBaseName = null;
        drawOps = new ArrayList<>();
        version++;
    }

    /** Sets the drawing layer from the Draw screen: the flat result and the operations in it. */
    public void setDrawing(Bitmap rendered, List<DrawOp> ops) {
        overlay = rendered;
        drawOps = ops != null ? ops : new ArrayList<DrawOp>();
        version++;
    }

    /** Removes the drawings a crop had made part of the picture. */
    public void dropDrawingBase() {
        drawingBase = null;
        drawingBaseName = null;
        version++;
    }

    public void clearPreviews() {
        preview = null;
        previewNoOverlay = null;
        original = null;
        originalPreview = null;
    }

    /** CPU composite of base and overlay (no adjustments). Used as a fallback. */
    public Bitmap compositeWithoutFilters() {
        Bitmap out = base.copy(Bitmap.Config.ARGB_8888, true);
        if (overlay != null) {
            new Canvas(out).drawBitmap(overlay, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        return out;
    }

    private void release() {
        clearPreviews();
        overlay = null;
        drawingBase = null;
        drawOps = new ArrayList<>();
        base = null;
    }
}
