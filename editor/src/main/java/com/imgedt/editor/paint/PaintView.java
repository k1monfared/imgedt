package com.imgedt.editor.paint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the photo and lets the user draw on it: brushes, shapes, text and
 * stickers. Everything is kept as {@link DrawOp}s in photo coordinates and only
 * turned into pixels at full size in {@link #getResult()}.
 */
public class PaintView extends View {

    public interface Listener {
        /** Undo or redo availability may have changed. */
        void onHistoryChanged();

        /** An entity was selected, or the selection was cleared (null). */
        void onSelectionChanged(DrawOp.Entity selected);

        /** The already selected entity was tapped again. */
        void onEntityTapped(DrawOp.Entity entity);
    }

    public static final int TOOL_BRUSH = 0;
    public static final int TOOL_SHAPE = 1;
    /** Nothing chosen yet: a finger on the photo draws nothing. */
    public static final int TOOL_NONE = 2;

    private Listener listener;
    private int photoWidth, photoHeight;
    private Bitmap background;      // photo with adjustments, any size, same aspect
    private Bitmap existingOverlay; // drawings made earlier, full photo size

    private final List<DrawOp> ops = new ArrayList<>();
    private final List<DrawOp> redo = new ArrayList<>();
    /** True once anything was drawn, undone or changed since the screen opened. */
    private boolean modified;

    private int tool = TOOL_BRUSH;
    private int brush = DrawOp.Stroke.PEN;
    private int shapeType = DrawOp.Shape.RECTANGLE;
    private boolean shapeFilled = false;
    private int color = Color.WHITE;
    private float brushSizePx; // on screen

    private final Matrix photoToView = new Matrix();
    private final Matrix viewToPhoto = new Matrix();
    private float viewScale = 1f;
    private final RectF photoRect = new RectF();

    private Bitmap cache;
    private boolean cacheDirty = true;

    private DrawOp current;
    private DrawOp.Entity selected;
    private boolean movingEntity;
    private boolean movedSinceDown;
    /** The touch that selected the entity: lifting it isn't a tap on the selection. */
    private boolean justSelected;
    private float lastX, lastY;
    private float startDist, startAngle, startSize, startRotation;
    private boolean twoFinger;
    /** Dragging one of the round handles on the selection. */
    private boolean onHandle;
    /** A finger is down outside the selection: a tap lets it go, two fingers change it. */
    private boolean pendingDeselect;
    private float downViewX, downViewY;
    private boolean droppedFlatDrawings;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PaintView(Context context) {
        super(context);
        brushSizePx = dp(8);
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setColor(Color.WHITE);
        framePaint.setStrokeWidth(dp(1.5f));
        framePaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        framePaint.setShadowLayer(dp(2), 0, 0, 0x80000000);
        if (Build.VERSION.SDK_INT < 28) {
            // Blur (neon glow) and shadows need software drawing on older versions
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Sets up an empty drawing area of the given photo size. */
    public void init(int width, int height) {
        setPhoto(width, height, null, null);
    }

    /**
     * @param background      photo shown under the drawing (any size, same aspect), may be null
     * @param existingOverlay drawings made earlier at full size, may be null
     */
    public void setPhoto(int width, int height, Bitmap background, Bitmap existingOverlay) {
        setPhoto(width, height, background, existingOverlay, null);
    }

    /**
     * Like {@link #setPhoto(int, int, Bitmap, Bitmap)}, and puts back drawings, shapes,
     * text and stickers from an earlier visit so they can be moved, changed or undone.
     * The view works on copies, so cancelling leaves the earlier list as it was.
     */
    public void setPhoto(int width, int height, Bitmap background, Bitmap existingOverlay,
                         List<DrawOp> earlierOps) {
        photoWidth = width;
        photoHeight = height;
        this.background = background;
        this.existingOverlay = existingOverlay;
        ops.clear();
        ops.addAll(DrawOp.copyAll(earlierOps));
        redo.clear();
        selected = null;
        modified = false;
        droppedFlatDrawings = false;
        updateMatrix();
        cacheDirty = true;
        invalidate();
    }

    // -------------------------------------------------------------- settings

    public void setTool(int tool) {
        this.tool = tool;
    }

    public void setBrush(int brush) {
        this.brush = brush;
        this.tool = TOOL_BRUSH;
    }

    public void setShape(int type, boolean filled) {
        this.shapeType = type;
        this.shapeFilled = filled;
        this.tool = TOOL_SHAPE;
    }

    public int getBrush() {
        return brush;
    }

    public void setBrushColor(int color) {
        this.color = color;
        if (selected != null) {
            selected.color = color;
            invalidate();
        }
    }

    public int getBrushColor() {
        return color;
    }

    /** Brush width in screen pixels. */
    public void setBrushSize(float size) {
        this.brushSizePx = size;
    }

    /** Brush width in screen pixels. */
    public float getBrushSize() {
        return brushSizePx;
    }

    /** Kept for older callers: scales the color's alpha. */
    public void setBrushAlpha(float alpha) {
        color = Color.argb(Math.round(255 * Math.max(0, Math.min(1, alpha))),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public void setEraser(boolean eraser) {
        setBrush(eraser ? DrawOp.Stroke.ERASER : DrawOp.Stroke.PEN);
    }

    // ---------------------------------------------------------------- history

    public boolean canUndo() {
        return !ops.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean hasChanges() {
        return modified;
    }

    /** Copies of everything drawn, in order, for keeping it editable after Done. */
    public List<DrawOp> getOps() {
        return DrawOp.copyAll(ops);
    }

    public void undo() {
        if (ops.isEmpty()) return;
        DrawOp op = ops.remove(ops.size() - 1);
        redo.add(op);
        if (op == selected) select(null);
        changed();
    }

    public void redo() {
        if (redo.isEmpty()) return;
        ops.add(redo.remove(redo.size() - 1));
        changed();
    }

    public void clearAll() {
        if (ops.isEmpty()) return;
        ops.clear();
        redo.clear();
        select(null);
        changed();
    }

    public boolean hasTexts() {
        for (DrawOp op : ops) {
            if (op instanceof DrawOp.Text) return true;
        }
        return false;
    }

    /** Lines, shapes and stickers, including those a crop made part of the picture. */
    public boolean hasDrawings() {
        if (existingOverlay != null) return true;
        for (DrawOp op : ops) {
            if (!(op instanceof DrawOp.Text)) return true;
        }
        return false;
    }

    public void clearTexts() {
        if (hasTexts()) clear(true);
    }

    public void clearDrawings() {
        if (!hasDrawings()) return;
        if (existingOverlay != null) {
            existingOverlay = null;
            droppedFlatDrawings = true;
        }
        clear(false);
    }

    /** True once {@link #clearDrawings} removed drawings that were flattened earlier. */
    public boolean droppedFlatDrawings() {
        return droppedFlatDrawings;
    }

    private void clear(boolean texts) {
        for (int i = ops.size() - 1; i >= 0; i--) {
            if (ops.get(i) instanceof DrawOp.Text == texts) ops.remove(i);
        }
        redo.clear();
        select(null);
        changed();
    }

    private void changed() {
        modified = true;
        cacheDirty = true;
        invalidate();
        if (listener != null) listener.onHistoryChanged();
    }

    // --------------------------------------------------------------- entities

    /** Adds an entity at the center of the visible photo and selects it. */
    public void addEntity(DrawOp.Entity e) {
        e.cx = photoWidth / 2f;
        e.cy = photoHeight / 2f;
        if (e.size <= 0) e.size = Math.min(photoWidth, photoHeight) / 8f;
        ops.add(e);
        redo.clear();
        select(e);
        changed();
    }

    public DrawOp.Entity getSelected() {
        return selected;
    }

    public void deleteSelected() {
        if (selected == null) return;
        ops.remove(selected);
        redo.clear();
        select(null);
        changed();
    }

    public void select(DrawOp.Entity e) {
        if (selected == e) return;
        selected = e;
        invalidate();
        if (listener != null) listener.onSelectionChanged(e);
    }

    public void entityChanged() {
        modified = true;
        invalidate();
    }

    // ----------------------------------------------------------------- output

    /**
     * Renders everything drawn (including earlier drawings) at full photo size,
     * on a transparent bitmap. Returns null before {@link #setPhoto} or {@link #init}.
     */
    public Bitmap getResult() {
        if (photoWidth <= 0 || photoHeight <= 0) return null;
        Bitmap out = Bitmap.createBitmap(photoWidth, photoHeight, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (existingOverlay != null) {
            c.drawBitmap(existingOverlay, null, new RectF(0, 0, photoWidth, photoHeight), bitmapPaint);
        }
        drawLines(c, 1f);
        drawEntities(c);
        return out;
    }

    public void recycle() {
        ops.clear();
        redo.clear();
        if (cache != null) cache.recycle();
        cache = null;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateMatrix();
        if (cache != null) cache.recycle();
        cache = null;
        cacheDirty = true;
    }

    private void updateMatrix() {
        int vw = getWidth(), vh = getHeight();
        photoToView.reset();
        if (vw <= 0 || vh <= 0 || photoWidth <= 0 || photoHeight <= 0) return;
        viewScale = Math.min((float) vw / photoWidth, (float) vh / photoHeight);
        float dx = (vw - photoWidth * viewScale) / 2f;
        float dy = (vh - photoHeight * viewScale) / 2f;
        photoToView.setScale(viewScale, viewScale);
        photoToView.postTranslate(dx, dy);
        photoToView.invert(viewToPhoto);
        photoRect.set(dx, dy, dx + photoWidth * viewScale, dy + photoHeight * viewScale);
    }

    private void drawLines(Canvas c, float deviceScale) {
        for (DrawOp op : ops) {
            if (!(op instanceof DrawOp.Entity)) OverlayPainter.draw(c, op, deviceScale);
        }
    }

    private void drawEntities(Canvas c) {
        for (DrawOp op : ops) {
            if (op instanceof DrawOp.Entity) OverlayPainter.draw(c, op, 1f);
        }
    }

    private void rebuildCache() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (cache == null) cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        cache.eraseColor(Color.TRANSPARENT);
        Canvas c = new Canvas(cache);
        c.clipRect(photoRect);
        if (existingOverlay != null) c.drawBitmap(existingOverlay, null, photoRect, bitmapPaint);
        c.concat(photoToView);
        drawLines(c, viewScale);
        cacheDirty = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (photoWidth <= 0) return;
        if (background != null) canvas.drawBitmap(background, null, photoRect, bitmapPaint);
        if (cacheDirty) rebuildCache();

        boolean liveEraser = current instanceof DrawOp.Stroke
                && ((DrawOp.Stroke) current).brush == DrawOp.Stroke.ERASER;
        if (liveEraser && cache != null) {
            // Erase straight into the cache so the photo underneath shows through
            Canvas c = new Canvas(cache);
            c.clipRect(photoRect);
            c.concat(photoToView);
            OverlayPainter.draw(c, current, viewScale);
        }
        if (cache != null) canvas.drawBitmap(cache, 0, 0, null);

        canvas.save();
        canvas.clipRect(photoRect);
        canvas.concat(photoToView);
        if (current != null && !liveEraser) OverlayPainter.draw(canvas, current, viewScale);
        drawEntities(canvas);
        canvas.restore();

        if (selected != null) drawSelectionFrame(canvas, selected);
    }

    private void drawSelectionFrame(Canvas canvas, DrawOp.Entity e) {
        float[] size = OverlayPainter.measure(e);
        float pad = dp(6) / viewScale;
        canvas.save();
        canvas.concat(photoToView);
        canvas.translate(e.cx, e.cy);
        canvas.rotate(e.rotation);
        framePaint.setStrokeWidth(dp(1.5f) / viewScale);
        canvas.drawRect(-size[0] / 2 - pad, -size[1] / 2 - pad, size[0] / 2 + pad, size[1] / 2 + pad, framePaint);
        canvas.restore();

        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (float[] h : handles()) {
            dot.setColor(Color.WHITE);
            canvas.drawCircle(h[0], h[1], dp(7), dot);
            dot.setColor(0xFF3DADEE);
            canvas.drawCircle(h[0], h[1], dp(5), dot);
        }
    }

    /** Where the selection's two handles are on screen: at its left and right sides. */
    float[][] handles() {
        float[] size = OverlayPainter.measure(selected);
        double turn = Math.toRadians(selected.rotation);
        float reach = size[0] / 2 + dp(6) / viewScale;
        float[][] out = new float[2][];
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? -reach : reach;
            float[] at = {selected.cx + (float) (side * Math.cos(turn)), selected.cy + (float) (side * Math.sin(turn))};
            photoToView.mapPoints(at);
            out[i] = at;
        }
        return out;
    }

    private boolean onAHandle(float x, float y) {
        if (selected == null) return false;
        for (float[] h : handles()) {
            if (Math.hypot(x - h[0], y - h[1]) <= dp(22)) return true;
        }
        return false;
    }

    /** Sizes and turns the selection by how far and which way the fingers have gone. */
    private void transform(float distance, float angle) {
        if (startDist > 0) {
            float maxSize = Math.max(photoWidth, photoHeight);
            selected.size = Math.max(8f, Math.min(maxSize, startSize * distance / startDist));
        }
        selected.rotation = startRotation + (angle - startAngle);
    }

    private void startTransform(float distance, float angle) {
        startDist = distance;
        startAngle = angle;
        startSize = selected.size;
        startRotation = selected.rotation;
    }

    private float fromCentre(float x, float y) {
        return (float) Math.hypot(x - selected.cx, y - selected.cy);
    }

    private float aroundCentre(float x, float y) {
        return (float) Math.toDegrees(Math.atan2(y - selected.cy, x - selected.cx));
    }

    // ----------------------------------------------------------------- touch

    private float[] toPhoto(float x, float y) {
        float[] p = {x, y};
        viewToPhoto.mapPoints(p);
        return p;
    }

    private DrawOp.Entity entityAt(float px, float py) {
        float slop = dp(12) / viewScale;
        for (int i = ops.size() - 1; i >= 0; i--) {
            DrawOp op = ops.get(i);
            if (op instanceof DrawOp.Entity && OverlayPainter.hitTest((DrawOp.Entity) op, px, py, slop)) {
                return (DrawOp.Entity) op;
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (photoWidth <= 0) return false;
        int action = event.getActionMasked();
        float[] p = toPhoto(event.getX(), event.getY());

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                movedSinceDown = false;
                twoFinger = false;
                onHandle = false;
                pendingDeselect = false;
                movingEntity = false;
                downViewX = event.getX();
                downViewY = event.getY();
                if (onAHandle(event.getX(), event.getY())) {
                    onHandle = true;
                    startTransform(fromCentre(p[0], p[1]), aroundCentre(p[0], p[1]));
                    return true;
                }
                DrawOp.Entity hit = entityAt(p[0], p[1]);
                if (hit != null) {
                    justSelected = hit != selected;
                    select(hit);
                    movingEntity = true;
                    lastX = p[0];
                    lastY = p[1];
                    return true;
                }
                if (selected != null) {
                    pendingDeselect = true;
                    return true;
                }
                startDrawing(p[0], p[1]);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() == 2) {
                    if (current != null) {
                        current = null; // a second finger cancels the stroke
                        invalidate();
                    }
                    pendingDeselect = false;
                    if (selected == null) {
                        float[] mid = toPhoto((event.getX(0) + event.getX(1)) / 2,
                                (event.getY(0) + event.getY(1)) / 2);
                        DrawOp.Entity between = entityAt(mid[0], mid[1]);
                        if (between != null) select(between);
                    }
                    if (selected != null) {
                        twoFinger = true;
                        movingEntity = true;
                        startTransform(pointerDistance(event), pointerAngle(event));
                    }
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean far = Math.hypot(event.getX() - downViewX, event.getY() - downViewY)
                        > ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (onHandle && selected != null) {
                    // The finger's distance is in photo pixels, as the text's size is.
                    transform(fromCentre(p[0], p[1]), aroundCentre(p[0], p[1]));
                    modified = true;
                    invalidate();
                } else if (movingEntity && selected != null) {
                    if (twoFinger && event.getPointerCount() >= 2) {
                        transform(pointerDistance(event), pointerAngle(event));
                    } else if (!twoFinger && (movedSinceDown || far)) {
                        selected.cx += p[0] - lastX;
                        selected.cy += p[1] - lastY;
                        lastX = p[0];
                        lastY = p[1];
                    } else {
                        return true; // still a tap
                    }
                    movedSinceDown = true;
                    modified = true;
                    invalidate();
                } else if (current != null) {
                    for (int h = 0; h < event.getHistorySize(); h++) {
                        float[] hp = toPhoto(event.getHistoricalX(h), event.getHistoricalY(h));
                        continueDrawing(hp[0], hp[1]);
                    }
                    continueDrawing(p[0], p[1]);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (twoFinger && event.getPointerCount() <= 2) {
                    twoFinger = false;
                    movingEntity = false;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pendingDeselect) {
                    pendingDeselect = false;
                    select(null);
                    return true;
                }
                if (movingEntity && selected != null && !movedSinceDown && !justSelected && listener != null) {
                    listener.onEntityTapped(selected);
                }
                movingEntity = false;
                twoFinger = false;
                onHandle = false;
                finishDrawing();
                return true;
            case MotionEvent.ACTION_CANCEL:
                onHandle = false;
                pendingDeselect = false;
                movingEntity = false;
                twoFinger = false;
                current = null;
                cacheDirty = true;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void startDrawing(float x, float y) {
        if (tool == TOOL_NONE) return;
        float width = brushSizePx / viewScale;
        if (tool == TOOL_SHAPE) {
            current = new DrawOp.Shape(shapeType, color, width, shapeFilled, x, y);
        } else {
            DrawOp.Stroke s = new DrawOp.Stroke(brush, color, brush == DrawOp.Stroke.ERASER ? width * 2f : width);
            s.add(x, y);
            current = s;
        }
        invalidate();
    }

    private void continueDrawing(float x, float y) {
        if (current instanceof DrawOp.Shape) {
            DrawOp.Shape s = (DrawOp.Shape) current;
            s.x1 = x;
            s.y1 = y;
        } else if (current instanceof DrawOp.Stroke) {
            DrawOp.Stroke s = (DrawOp.Stroke) current;
            float dx = x - s.lastX(), dy = y - s.lastY();
            float minStep = 1.5f / viewScale;
            if (dx * dx + dy * dy >= minStep * minStep) s.add(x, y);
        }
    }

    private void finishDrawing() {
        if (current == null) return;
        DrawOp op = current;
        current = null;
        if (op instanceof DrawOp.Shape) {
            DrawOp.Shape s = (DrawOp.Shape) op;
            float min = dp(4) / viewScale;
            if (Math.abs(s.x1 - s.x0) < min && Math.abs(s.y1 - s.y0) < min) {
                invalidate();
                return;
            }
        }
        ops.add(op);
        redo.clear();
        changed();
    }

    private static float pointerDistance(MotionEvent e) {
        float dx = e.getX(1) - e.getX(0), dy = e.getY(1) - e.getY(0);
        return (float) Math.hypot(dx, dy);
    }

    private static float pointerAngle(MotionEvent e) {
        return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)));
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
