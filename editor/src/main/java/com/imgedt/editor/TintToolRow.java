package com.imgedt.editor;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A tint row in the tools list, after Telegram's PhotoEditRadioCell: the name on
 * the left and one radio dot per color, the first meaning no tint.
 */
public class TintToolRow extends FrameLayout {

    public interface Callback {
        void onTintPicked(int color);
    }

    private final int[] colors;
    private final RadioDot[] dots;
    private int current;

    public TintToolRow(Context context, String name, int[] colors, int selected, Callback callback) {
        super(context);
        this.colors = colors;
        this.current = selected;

        TextView nameView = new TextView(context);
        nameView.setGravity(Gravity.RIGHT);
        nameView.setTextColor(0xFFFFFFFF);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setText(name);
        LayoutParams nameLp = new LayoutParams(dp(80), LayoutParams.WRAP_CONTENT);
        nameLp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        addView(nameView, nameLp);

        LinearLayout row = new LinearLayout(context);
        dots = new RadioDot[colors.length];
        for (int i = 0; i < colors.length; i++) {
            final int color = colors[i];
            RadioDot dot = new RadioDot(context, 20);
            dot.setColor(color == 0 ? 0xFFFFFFFF : color);
            dot.setContentDescription(color == 0 ? name + ": none" : name + ": color " + i);
            dot.setOnClickListener(v -> {
                if (current == color) return;
                current = color;
                refresh(true);
                callback.onTintPicked(color);
            });
            dots[i] = dot;
            row.addView(dot, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        }
        LayoutParams rowLp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(40));
        rowLp.leftMargin = dp(96);
        rowLp.rightMargin = dp(24);
        addView(row, rowLp);
        refresh(false);
    }

    public int getColor() {
        return current;
    }

    public void setColor(int color) {
        current = color;
        refresh(false);
    }

    private void refresh(boolean animated) {
        for (int i = 0; i < dots.length; i++) dots[i].setChecked(colors[i] == current, animated);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(40), MeasureSpec.EXACTLY));
    }

    private int dp(float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
