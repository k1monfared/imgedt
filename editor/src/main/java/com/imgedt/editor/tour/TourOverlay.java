package com.imgedt.editor.tour;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.imgedt.editor.Label;
import com.imgedt.editor.R;
import com.imgedt.editor.Ui;

import java.util.List;

/**
 * Darkens the screen except for the current step's controls, rings them, and
 * puts a card with the explanation on the other half. Touches stay here.
 */
final class TourOverlay extends FrameLayout {

    private static final int SCRIM = 0xD908080B;

    private final String part;
    private final List<Tour.Step> steps;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hole = new RectF();
    private final RectF drawn = new RectF();
    private final LinearLayout card;
    private final TextView count, title, body, back, next;
    private int index;

    /** A target that moves, or is laid out late, takes the ring with it. */
    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        measureHole();
        if (!hole.equals(drawn)) {
            placeCard();
            invalidate();
        }
        return true;
    };

    TourOverlay(Context context, String part, List<Tour.Step> steps) {
        super(context);
        this.part = part;
        this.steps = steps;
        setWillNotDraw(false);
        setClickable(true);

        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(0xFF1F1F21, dp(20)));
        card.setPadding(dp(20), dp(18), dp(12), dp(8));
        card.setClickable(true);
        count = text(12, Ui.ACCENT);
        title = text(20, Color.WHITE);
        title.setPadding(0, dp(6), 0, 0);
        body = text(15, 0xFFC4C4C8);
        body.setPadding(0, dp(8), dp(8), dp(8));

        LinearLayout buttons = new LinearLayout(context);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView skip = button(R.string.tour_skip);
        skip.setOnClickListener(v -> finish());
        // Lines up with the text above, not with its own padding.
        skip.setPadding(0, dp(12), dp(14), dp(12));
        buttons.addView(skip);
        Ui.addSpacer(buttons);
        back = button(R.string.tour_back);
        back.setOnClickListener(v -> show(index - 1));
        buttons.addView(back);
        next = button(R.string.tour_next);
        next.setTextColor(Ui.ACCENT);
        next.setOnClickListener(v -> {
            if (index == this.steps.size() - 1) finish();
            else show(index + 1);
        });
        buttons.addView(next);
        card.addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        show(0);
    }

    private TextView text(int size, int color) {
        TextView t = new Label(getContext());
        t.setTextSize(size);
        t.setTextColor(color);
        card.addView(t);
        return t;
    }

    private TextView button(int label) {
        TextView b = Ui.textButton(getContext(), getContext().getString(label));
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        return b;
    }

    private void show(int step) {
        index = step;
        Tour.Step s = steps.get(step);
        count.setText(getContext().getString(R.string.tour_step, step + 1, steps.size()));
        title.setText(s.title);
        body.setText(s.body);
        back.setVisibility(step > 0 ? VISIBLE : GONE);
        next.setText(step == steps.size() - 1 ? R.string.tour_done : R.string.tour_next);
        measureHole();
        placeCard();
        invalidate();
    }

    /** Skip, Done and the back button all end here: the part isn't shown again. */
    void finish() {
        Tour.markSeen(getContext(), part);
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) parent.removeView(this);
    }

    private void measureHole() {
        hole.setEmpty();
        int[] origin = new int[2], at = new int[2];
        getLocationInWindow(origin);
        for (View target : steps.get(index).targets) {
            if (!target.isShown() || target.getWidth() == 0) continue;
            target.getLocationInWindow(at);
            int left = at[0] - origin[0], top = at[1] - origin[1];
            hole.union(left, top, left + target.getWidth(), top + target.getHeight());
        }
        if (!hole.isEmpty()) {
            float pad = dp(4);
            hole.inset(-pad, -pad);
            hole.intersect(dp(2), dp(2), getWidth() - dp(2), getHeight() - dp(2));
        }
    }

    /** At the bottom, unless the ringed controls are in the lower half. */
    private void placeCard() {
        boolean top = !hole.isEmpty() && hole.centerY() > getHeight() / 2f;
        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        Rect bars = new Rect();
        WindowInsets insets = getRootWindowInsetsCompat();
        if (insets != null) {
            bars.set(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        }
        lp.gravity = top ? Gravity.TOP : Gravity.BOTTOM;
        lp.setMargins(dp(16) + bars.left, dp(16) + bars.top, dp(16) + bars.right,
                dp(16) + bars.bottom);
        card.setLayoutParams(lp);
    }

    @SuppressWarnings("deprecation")
    private WindowInsets getRootWindowInsetsCompat() {
        return android.os.Build.VERSION.SDK_INT >= 23 ? getRootWindowInsets() : null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(follow);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(follow);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawn.set(hole);
        float w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SCRIM);
        if (hole.isEmpty()) {
            canvas.drawRect(0, 0, w, h, paint);
            return;
        }
        canvas.drawRect(0, 0, w, hole.top, paint);
        canvas.drawRect(0, hole.bottom, w, h, paint);
        canvas.drawRect(0, hole.top, hole.left, hole.bottom, paint);
        canvas.drawRect(hole.right, hole.top, w, hole.bottom, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Ui.ACCENT);
        canvas.drawRoundRect(hole, dp(12), dp(12), paint);
    }

    private int dp(float value) {
        return Ui.dp(getContext(), value);
    }
}
