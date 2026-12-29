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

import java.util.ArrayList;
import java.util.List;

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
    /** True once the photo or the frame was placed by hand, or around four corners. */
    private boolean placedByHand;

    public CropView(Context context) {
        super(context);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                if (state == null) return false;
                float sf = detector.getScaleFactor();
                float newScale = state.scale * sf;
                if (newScale < state.minimumScale * 0.5f || newScale > 30f) return false;
                placedByHand = true;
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
        areaView.setLimiter(this::dragFrame);
    }

    /**
     * A frame edge being dragged. The photo stays where it is on screen, and unless
     * empty areas are allowed the frame stops at the photo's edges.
     */
    RectF dragFrame(RectF from, RectF to, boolean keepShape) {
        if (state == null) return to;
        float cx = from.centerX(), cy = from.centerY();
        RectF got = new RectF(to);
        if (!allowBlackAreas) {
            RectF start = new RectF(from), wanted = new RectF(to);
            start.offset(-cx, -cy);
            wanted.offset(-cx, -cy);
            got = state.limit(start, wanted, keepShape);
            got.offset(cx, cy);
        }
        placedByHand = true;
        // The transform is measured from the frame's middle, which has just moved.
        state.translate(cx - got.centerX(), cy - got.centerY());
        invalidate();
        return got;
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
        placedByHand = false;
        fitContentInBounds();
    }

    /**
     * Apply rotation in 90-degree increments.
     */
    public void rotate90(int degrees) {
        if (state == null || areaView == null) return;
        state.quarterTurn(degrees);
        state.quarterTurns = (state.quarterTurns + 1) % 4;
        boolean h = state.flippedH;
        state.flippedH = state.flippedV;
        state.flippedV = h;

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
        if (!placedByHand && areaView != null && !state.isCornered() && !allowBlackAreas) {
            // Start from the photo just filling the frame each time, so the zoom is only
            // what this angle needs: turning back gives the photo its size back.
            state.resetTransform(areaView.getCropRect());
            state.rotate(angle, 0, 0);
        } else {
            // Placed by hand: from where it was when the turn began, so turning back
            // still undoes the zoom the turn added.
            if (!state.matrix.equals(afterTurn)) beginTilt();
            state.matrix.set(beforeTilt);
            state.scale = beforeScale;
            state.x = beforeX;
            state.y = beforeY;
            state.rotation = beforeRotation;
            state.rotate(angle - beforeRotation, 0, 0);
        }
        fitContentInBounds();
        afterTurn.set(state.matrix);
        invalidate();
    }

    // ------------------------------------------------------------- perspective

    static final int VERTICAL = 1, HORIZONTAL = 2, SHEAR = 3;

    private final Matrix beforeTilt = new Matrix();
    /** The transform after the last turn, to tell whether anything moved the photo since. */
    private final Matrix afterTurn = new Matrix();
    private float beforeScale, beforeX, beforeY, beforeRotation;

    /** Remembers the zoom, so turning a perspective dial back undoes the zooming too. */
    void beginTilt() {
        if (state == null) return;
        beforeTilt.set(state.matrix);
        beforeScale = state.scale;
        beforeX = state.x;
        beforeY = state.y;
        beforeRotation = state.rotation;
    }

    void setTilt(int which, float degrees) {
        if (state == null) return;
        state.matrix.set(beforeTilt);
        state.scale = beforeScale;
        state.x = beforeX;
        state.y = beforeY;
        if (which == VERTICAL) state.vertical = degrees;
        else if (which == HORIZONTAL) state.horizontal = degrees;
        else state.shear = degrees;
        fitContentInBounds();
    }

    float getTilt(int which) {
        if (state == null) return 0;
        return which == VERTICAL ? state.vertical : which == HORIZONTAL ? state.horizontal : state.shear;
    }

    /** Puts one dial back to zero and leaves the others as they are. */
    void resetDial(int which) {
        if (state == null || areaView == null) return;
        float roll = which == 0 ? 0 : state.rotation;
        if (which == VERTICAL) state.vertical = 0;
        else if (which == HORIZONTAL) state.horizontal = 0;
        else if (which == SHEAR) state.shear = 0;
        // Unless it was placed by hand, the photo also loses the zoom the dial needed.
        if (!placedByHand) state.resetTransform(areaView.getCropRect());
        state.rotate(roll - state.rotation, 0, 0);
        fitContentInBounds();
    }

    /** Takes away the four corners, and frames the photo as it was shaped before. */
    void resetCorners() {
        if (state == null || areaView == null || !state.isCornered()) return;
        float since = state.rotation, before = state.uncorner();
        float roll = since != 0 ? since : before;
        areaView.setLockedAspectRatio(0);
        areaView.calculateInitialRect(state.getOrientedWidth() / state.getOrientedHeight());
        state.resetTransform(areaView.getCropRect());
        placedByHand = false;
        state.rotate(roll, 0, 0);
        fitContentInBounds();
    }

    /** Bitmap pixels, through mirroring, turns and perspective, around the middle. */
    private Homography placed() {
        return Homography.translate(-bitmap.getWidth() / 2.0, -bitmap.getHeight() / 2.0)
                .then(state.upright()).then(state.warp());
    }

    /** Puts the photo up in {@code corners} for its four dots to be dragged. */
    void showCorners(CornersView corners) {
        if (state == null) return;
        corners.show(bitmap, placed(), state.getOrientedWidth(), state.getOrientedHeight());
    }

    /**
     * Makes the four-cornered shape into an upright rectangle and frames it.
     *
     * @param quad corners as {@link CornersView#corners} gives them
     * @return false when they can't be the corners of a rectangle
     */
    boolean flatten(double[] quad) {
        if (state == null || areaView == null || !Perspective.isConvex(quad)) return false;
        Perspective.Flat flat = Perspective.flatten(quad, state.getOrientedWidth(),
                state.getOrientedHeight(), state.warp().isIdentity());
        state.cornered(flat.map);
        areaView.setLockedAspectRatio(0);
        areaView.calculateInitialRect((float) (flat.width / flat.height));
        RectF frame = areaView.getCropRect();
        state.resetTransform(frame);
        state.scale((float) (frame.width() / flat.width) / state.scale, 0, 0);
        placedByHand = true;
        fitContentInBounds();
        return true;
    }

    /** The straight edges of the photo, in pixels of the shown bitmap. */
    static List<double[]> edges(Bitmap bitmap) {
        float shrink = Math.min(1f, 640f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        int w = Math.max(3, Math.round(bitmap.getWidth() * shrink));
        int h = Math.max(3, Math.round(bitmap.getHeight() * shrink));
        Bitmap small = Bitmap.createScaledBitmap(bitmap, w, h, true);
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        if (small != bitmap) small.recycle();
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            pixels[i] = (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
        }
        List<double[]> lines = LineFinder.find(pixels, w, h);
        double kx = (double) bitmap.getWidth() / w, ky = (double) bitmap.getHeight() / h;
        for (double[] l : lines) {
            l[0] *= kx;
            l[1] *= ky;
            l[2] *= kx;
            l[3] *= ky;
        }
        return lines;
    }

    /**
     * Sets straightening, vertical and horizontal from the photo's own lines.
     *
     * @param lines as {@link #edges} gives them
     * @return false when there is too little to go by
     */
    boolean level(List<double[]> lines) {
        if (state == null || areaView == null) return false;
        Homography settled = Homography.translate(-bitmap.getWidth() / 2.0, -bitmap.getHeight() / 2.0)
                .then(state.upright()).then(state.flat);
        List<double[]> seen = new ArrayList<>();
        for (double[] l : lines) {
            double[] a = settled.apply(l[0], l[1]), b = settled.apply(l[2], l[3]);
            seen.add(new double[]{a[0], a[1], b[0], b[1]});
        }
        double[] found = AutoPerspective.solve(seen, state.getOrientedWidth(), state.getOrientedHeight());
        if (found == null) return false;
        state.resetTransform(areaView.getCropRect());
        state.vertical = (float) found[1];
        state.horizontal = (float) found[2];
        state.shear = 0;
        state.rotate((float) found[0], 0, 0);
        fitContentInBounds();
        return true;
    }

    /** True when no dial is turned far enough to see. */
    boolean isLevel() {
        return Math.abs(state.rotation) < 0.3f && Math.abs(state.vertical) < 0.3f
                && Math.abs(state.horizontal) < 0.3f;
    }

    public void setAllowBlackAreas(boolean allow) {
        this.allowBlackAreas = allow;
        if (!allow) fitContentInBounds();
    }

    public boolean getAllowBlackAreas() {
        return allowBlackAreas;
    }

    /** Left and right swap, as seen on screen. */
    public void flipHorizontal() {
        if (state == null) return;
        state.flipHorizontal();
        fitContentInBounds();
    }

    /** Top and bottom swap, as seen on screen. */
    public void flipVertical() {
        if (state == null) return;
        state.flipVertical();
        fitContentInBounds();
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
        m.postConcat(state.warp().toMatrix());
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
        displayMatrix.postConcat(state.warp().toMatrix());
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
                        placedByHand |= dx != 0 || dy != 0;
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

    /** Unless empty areas are allowed, zooms and moves the photo to cover the frame. */
    private void fitContentInBounds() {
        if (state == null || areaView == null) return;
        if (!allowBlackAreas) {
            RectF cropRect = areaView.getCropRect();
            state.fit(cropRect.width(), cropRect.height());
        }
        invalidate();
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
