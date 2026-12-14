package com.imgedt.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.widget.TextView;

/**
 * Text centered by the letters the eye sees. Android centers the font's whole box,
 * accents and tails included, which leaves most words looking low, by an amount that
 * depends on the phone's font.
 */
public final class Label extends TextView {

    private final Rect bounds = new Rect();

    public Label(Context context) {
        super(context);
        setIncludeFontPadding(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        CharSequence text = getText();
        boolean lower = false;
        for (int i = 0; i < text.length() && !lower; i++) lower = Character.isLowerCase(text.charAt(i));
        int save = canvas.save();
        canvas.translate(0, -sink(getPaint(), lower, bounds));
        super.onDraw(canvas);
        canvas.restoreToCount(save);
    }

    /**
     * How far below the middle of the font's box the letters' middle is, in pixels.
     * Capitals and digits count alone; words with small letters are weighed between
     * the capitals and the small letters.
     */
    static float sink(Paint paint, boolean lower, Rect scratch) {
        Paint.FontMetrics font = paint.getFontMetrics();
        paint.getTextBounds("H", 0, 1, scratch);
        float middle = scratch.exactCenterY();
        if (lower) {
            paint.getTextBounds("x", 0, 1, scratch);
            middle = (middle + scratch.exactCenterY()) / 2f;
        }
        return middle - (font.ascent + font.descent) / 2f;
    }

    /** The baseline that centers capitals and small letters on {@code y}, for text drawn by hand. */
    public static float baseline(Paint paint, float y) {
        Rect r = new Rect();
        paint.getTextBounds("H", 0, 1, r);
        float middle = r.exactCenterY();
        paint.getTextBounds("x", 0, 1, r);
        return y - (middle + r.exactCenterY()) / 2f;
    }
}
