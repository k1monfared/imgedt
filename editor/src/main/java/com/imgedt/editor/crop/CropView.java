package com.imgedt.editor.crop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * View that displays the image being cropped and handles pan/zoom gestures.
 * Works in coordination with CropAreaView for the crop overlay.
 */
public class CropView extends View {

    private Bitmap bitmap;
    private CropState state;
    private CropAreaView areaView;

    private final Matrix displayMatrix = new Matrix();
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    private ScaleGestureDetector scaleDetector;
    private float lastTouchX, lastTouchY;
    private boolean isDragging;
    private int activePointerId = -1;
    private boolean allowBlackAreas = false;

    public CropView(Context context) {
        super(context);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                if (state == null) return false;
                float sf = detector.getScaleFactor();
                float newScale = state.scale * sf;
                if (newScale < state.minimumScale * 0.5f || newScale > 30f) return false;
                state.scale(sf, detector.getFocusX() - getWidth() / 2f, detector.getFocusY() - getHeight() / 2f);
                invalidate();
                return true;
            }
        });
    }

    public void setBitmap(Bitmap bitmap) {
        this.bitmap = bitmap;
        if (bitmap != null) {
            state = new CropState(bitmap.getWidth(), bitmap.getHeight());
        }
        invalidate();
    }

    public void setAreaView(CropAreaView areaView) {
        this.areaView = areaView;
    }

    public CropState getState() {
        return state;
    }

    /**
     * Reset the crop state to fit the bitmap into the given crop rect.
     */
    public void resetToFit(RectF cropRect) {
        if (state == null || cropRect == null) return;
        state.resetTransform(cropRect);
        invalidate();
    }

    /**
     * Apply rotation in 90-degree increments.
     */
    public void rotate90(int degrees) {
        if (state == null || areaView == null) return;
        state.orientation = (state.orientation + degrees + 360) % 360;

        // Swap crop rect dimensions to follow the rotation
        RectF oldCrop = areaView.getCropRect();
        float cx = oldCrop.centerX();
        float cy = oldCrop.centerY();
        float halfNewW = oldCrop.height() / 2;
        float halfNewH = oldCrop.width() / 2;
        RectF newCrop = new RectF(cx - halfNewW, cy - halfNewH, cx + halfNewW, cy + halfNewH);
        areaView.setCropRect(newCrop);

        state.resetTransform(newCrop);
        invalidate();
    }

    /**
     * Set free rotation angle.
     */
    public void setFreeRotation(float angle) {
        if (state == null) return;
        float delta = angle - state.rotation;
        state.rotate(delta, 0, 0);
        fitContentInBounds();
        invalidate();
    }

    public void setAllowBlackAreas(boolean allow) {
        this.allowBlackAreas = allow;
    }

    public boolean getAllowBlackAreas() {
        return allowBlackAreas;
    }

    /**
     * Mirror horizontally.
     */
    public void mirror() {
        if (state == null) return;
        state.mirrored = !state.mirrored;
        invalidate();
    }

    /** True when the crop, rotation or mirror differs from the untouched photo. */
    public boolean hasChanges() {
        if (state == null || areaView == null || bitmap == null) return false;
        RectF crop = areaView.getCropRect();
        float photoAspect = state.getOrientedWidth() / state.getOrientedHeight();
        float cropAspect = crop.width() / crop.height();
        return state.hasChanges() || Math.abs(photoAspect - cropAspect) > 0.01f;
    }

    /** Crops the bitmap shown in this view. */
    public Bitmap cropBitmap(int maxSide) {
        return cropBitmap(bitmap, 0, maxSide);
    }

    /**
     * Applies the current crop, rotation and mirror to {@code src}, which may be
     * larger than the bitmap shown in this view but must have the same aspect.
     *
     * @param src         the photo or drawing layer at full size
     * @param background  color for areas outside the photo (0 for transparent)
     * @param maxSide     longest side of the output
     */
    public Bitmap cropBitmap(Bitmap src, int background, int maxSide) {
        if (bitmap == null || state == null || areaView == null || src == null) return null;

        RectF cropRect = areaView.getCropRect();
        // Source pixels per pixel of the shown bitmap
        float k = src.getWidth() / state.width;
        float f = k / state.scale;
        float limit = Math.min(1f, maxSide / Math.max(cropRect.width() * f, cropRect.height() * f));
        f *= limit;

        int outW = Math.max(1, Math.round(cropRect.width() * f));
        int outH = Math.max(1, Math.round(cropRect.height() * f));

        Bitmap output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        if (background != 0) output.eraseColor(background);
        Canvas canvas = new Canvas(output);

        Matrix m = new Matrix();
        m.postTranslate(-src.getWidth() / 2f, -src.getHeight() / 2f);
        if (state.mirrored) m.postScale(-1, 1);
        m.postScale(1 / k, 1 / k);
        m.postRotate(state.orientation);
        m.postConcat(state.matrix);
        m.postScale(f, f);
        m.postTranslate(outW / 2f, outH / 2f);

        canvas.drawBitmap(src, m, bitmapPaint);
        return output;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || state == null) return;

        updateDisplayMatrix();
        canvas.drawBitmap(bitmap, displayMatrix, bitmapPaint);
    }

    private void updateDisplayMatrix() {
        if (areaView == null) return;
        RectF cropRect = areaView.getCropRect();
        float cx = cropRect.centerX();
        float cy = cropRect.centerY();

        displayMatrix.reset();
        displayMatrix.postTranslate(-bitmap.getWidth() / 2f, -bitmap.getHeight() / 2f);
        if (state.mirrored) displayMatrix.postScale(-1, 1);
        displayMatrix.postRotate(state.orientation);
        displayMatrix.postConcat(state.matrix);
        displayMatrix.postTranslate(cx, cy);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activePointerId = event.getPointerId(0);
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                isDragging = true;
                return true;

            case MotionEvent.ACTION_MOVE:
                if (isDragging && !scaleDetector.isInProgress()) {
                    int pointerIndex = event.findPointerIndex(activePointerId);
                    if (pointerIndex < 0) break;
                    float x = event.getX(pointerIndex);
                    float y = event.getY(pointerIndex);
                    float dx = x - lastTouchX;
                    float dy = y - lastTouchY;
                    lastTouchX = x;
                    lastTouchY = y;
                    if (state != null) {
                        state.translate(dx, dy);
                        invalidate();
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                activePointerId = -1;
                fitContentInBounds();
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                int pointerIndex = event.getActionIndex();
                int pointerId = event.getPointerId(pointerIndex);
                if (pointerId == activePointerId) {
                    int newIndex = pointerIndex == 0 ? 1 : 0;
                    lastTouchX = event.getX(newIndex);
                    lastTouchY = event.getY(newIndex);
                    activePointerId = event.getPointerId(newIndex);
                }
                return true;
        }
        return true;
    }

    /**
     * Ensure the image covers the crop rect completely.
     */
    private void fitContentInBounds() {
        if (state == null || areaView == null) return;

        RectF cropRect = areaView.getCropRect();
        float ow = state.getOrientedWidth();
        float oh = state.getOrientedHeight();

        // Build content rect
        RectF contentRect = new RectF(-ow / 2, -oh / 2, ow / 2, oh / 2);
        Matrix m = new Matrix(state.matrix);
        m.mapRect(contentRect);

        // Offset by crop center
        float cx = cropRect.centerX();
        float cy = cropRect.centerY();
        contentRect.offset(cx, cy);

        if (!allowBlackAreas) {
            // Check scale: ensure image covers the crop rect
            float minScale = Math.max(
                    cropRect.width() / contentRect.width() * state.scale,
                    cropRect.height() / contentRect.height() * state.scale
            );
            if (state.scale < minScale) {
                float sf = minScale / state.scale;
                state.scale(sf, 0, 0);
                // Recompute content rect
                contentRect.set(-ow / 2, -oh / 2, ow / 2, oh / 2);
                m = new Matrix(state.matrix);
                m.mapRect(contentRect);
                contentRect.offset(cx, cy);
            }

            // Check translation: push content back to cover crop rect
            float dx = 0, dy = 0;
            if (contentRect.left > cropRect.left) dx = cropRect.left - contentRect.left;
            else if (contentRect.right < cropRect.right) dx = cropRect.right - contentRect.right;
            if (contentRect.top > cropRect.top) dy = cropRect.top - contentRect.top;
            else if (contentRect.bottom < cropRect.bottom) dy = cropRect.bottom - contentRect.bottom;

            if (dx != 0 || dy != 0) {
                state.translate(dx, dy);
            }
        }

        invalidate();
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
