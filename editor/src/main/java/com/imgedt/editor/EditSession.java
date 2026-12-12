package com.imgedt.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import com.imgedt.editor.filter.FilterParams;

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
    /** Adjustments, tint, curves and blur. */
    public final FilterParams params = new FilterParams();
    /**
     * Preview of the photo with adjustments and overlay applied, for screens that
     * show the photo but don't render it with OpenGL (crop, draw). Transient.
     */
    public Bitmap preview;
    /** Preview with adjustments but without the overlay (background for drawing). */
    public Bitmap previewNoOverlay;
    /** True when there are edits that have not been saved or shared. */
    public boolean dirty;
    /** True once crop or rotate replaced the photo pixels. */
    public boolean baseEdited;
    /** Goes up each time the base or the overlay changes, so unchanged layers aren't written again. */
    public int version;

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
        version++;
    }

    public void setOverlay(Bitmap newOverlay) {
        overlay = newOverlay;
        version++;
    }

    public void clearPreviews() {
        preview = null;
        previewNoOverlay = null;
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
        base = null;
    }
}
