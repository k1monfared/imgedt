package com.imgedt.editor.paint;

import java.util.ArrayList;
import java.util.List;

/**
 * One thing drawn on the photo's drawing layer. All coordinates are in photo
 * pixels, so the same operations render at preview size and at full size.
 */
public abstract class DrawOp {

    public int color;

    /** An independent copy, so the Draw screen can change it without touching the kept drawing. */
    public abstract DrawOp copy();

    /** Copies every operation in order. */
    public static List<DrawOp> copyAll(List<DrawOp> ops) {
        List<DrawOp> out = new ArrayList<>();
        if (ops != null) {
            for (DrawOp op : ops) out.add(op.copy());
        }
        return out;
    }

    /** A freehand line made with one of the brushes. */
    public static final class Stroke extends DrawOp {
        public static final int PEN = 0;
        public static final int ARROW = 1;
        public static final int MARKER = 2;
        public static final int NEON = 3;
        public static final int ERASER = 4;
        /** Blurs the photo where it passes. Made part of the photo when Draw closes. */
        public static final int BLUR = 5;
        /** Turns the photo into large squares where it passes, to hide what is there. */
        public static final int CENSOR = 6;

        public final int brush;
        public final float width;
        private float[] points = new float[64];
        private int count; // number of floats used

        public Stroke(int brush, int color, float width) {
            this.brush = brush;
            this.color = color;
            this.width = width;
        }

        public void add(float x, float y) {
            if (count + 2 > points.length) {
                float[] grown = new float[points.length * 2];
                System.arraycopy(points, 0, grown, 0, count);
                points = grown;
            }
            points[count++] = x;
            points[count++] = y;
        }

        public int pointCount() {
            return count / 2;
        }

        public float x(int i) {
            return points[i * 2];
        }

        public float y(int i) {
            return points[i * 2 + 1];
        }

        public float lastX() {
            return points[count - 2];
        }

        public float lastY() {
            return points[count - 1];
        }

        @Override
        public Stroke copy() {
            Stroke s = new Stroke(brush, color, width);
            s.points = points.clone();
            s.count = count;
            return s;
        }
    }

    /** A rectangle, ellipse, star or straight arrow dragged from one corner to another. */
    public static final class Shape extends DrawOp {
        public static final int RECTANGLE = 0;
        public static final int ELLIPSE = 1;
        public static final int STAR = 2;
        public static final int ARROW = 3;

        public final int type;
        public final float width;
        public final boolean filled;
        public float x0, y0, x1, y1;

        public Shape(int type, int color, float width, boolean filled, float x, float y) {
            this.type = type;
            this.color = color;
            this.width = width;
            this.filled = filled;
            x0 = x1 = x;
            y0 = y1 = y;
        }

        @Override
        public Shape copy() {
            Shape s = new Shape(type, color, width, filled, x0, y0);
            s.x1 = x1;
            s.y1 = y1;
            return s;
        }
    }

    /** Text or an emoji sticker that can be moved, scaled and rotated. */
    public abstract static class Entity extends DrawOp {
        public float cx, cy;
        /** Text size in photo pixels. */
        public float size;
        /** Degrees, clockwise. */
        public float rotation;
        public boolean mirrored;

        /** Copies the position, size, turn, mirror and color into another entity. */
        <T extends Entity> T copyPlaceInto(T e) {
            e.color = color;
            e.cx = cx;
            e.cy = cy;
            e.size = size;
            e.rotation = rotation;
            e.mirrored = mirrored;
            return e;
        }
    }

    public static final class Text extends Entity {
        public static final int STYLE_PLAIN = 0;
        public static final int STYLE_OUTLINE = 1;
        public static final int STYLE_FRAME = 2;
        public static final int STYLE_SOFT_FRAME = 3;

        public static final int FONT_SANS = 0;
        public static final int FONT_SERIF = 1;
        public static final int FONT_MONO = 2;
        public static final int FONT_CONDENSED = 3;

        public String text = "";
        public int style = STYLE_PLAIN;
        public int font = FONT_SANS;
        /** -1 left, 0 center, 1 right. */
        public int align = 0;

        @Override
        public Text copy() {
            Text t = copyPlaceInto(new Text());
            t.text = text;
            t.style = style;
            t.font = font;
            t.align = align;
            return t;
        }
    }

    public static final class Sticker extends Entity {
        public String emoji;

        @Override
        public Sticker copy() {
            Sticker st = copyPlaceInto(new Sticker());
            st.emoji = emoji;
            return st;
        }
    }
}
