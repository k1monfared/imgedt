package com.imgedt.editor;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Toast;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers shared by the editor screens (no support library needed). */
public final class Ui {

    public static final int ACCENT = 0xFF4FC3F7;
    public static final int PANEL = 0xE0000000;

    private Ui() {
    }

    public static int dp(Context c, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics());
    }

    /** Full-screen black window that draws behind the system bars. */
    public static void setupFullscreen(Activity a) {
        Window w = a.getWindow();
        w.requestFeature(Window.FEATURE_NO_TITLE);
        w.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 21) {
            w.setNavigationBarColor(Color.BLACK);
        }
    }

    /** Pads {@code root} so its content stays clear of the navigation bar. */
    @SuppressWarnings("deprecation")
    public static void padForSystemBars(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), 0,
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();
    }

    public static TextView textButton(Context c, String text) {
        TextView btn = new Label(c);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        return btn;
    }

    public static ImageView iconButton(Context c, int drawableRes) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageResource(drawableRes);
        iv.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        iv.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        iv.setClickable(true);
        return iv;
    }

    public static void tint(ImageView iv, boolean active) {
        iv.setColorFilter(active ? ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
    }

    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable circle(int color, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        if (strokePx > 0) d.setStroke(strokePx, strokeColor);
        return d;
    }

    public static void addSpacer(LinearLayout row) {
        row.addView(new View(row.getContext()), new LinearLayout.LayoutParams(0, 1, 1));
    }

    /**
     * Gives every button on the screen a tool tip from its description, shown on a
     * long press, now and whenever the screen changes. Grids of photos are left alone,
     * since a long press there picks photos.
     */
    public static void installTooltips(final View root) {
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> addTooltips(root));
    }

    static void addTooltips(View v) {
        if (v instanceof AdapterView) return;
        CharSequence tip = v.getContentDescription();
        if (tip != null && tip.length() > 0 && v.isClickable()) {
            if (Build.VERSION.SDK_INT >= 26) {
                // A long-press listener of the view's own still comes first.
                if (!tip.equals(v.getTooltipText())) v.setTooltipText(tip);
            } else if (!v.isLongClickable() || v.getTag(R.id.tooltip_tag) != null) {
                v.setTag(R.id.tooltip_tag, Boolean.TRUE);
                v.setOnLongClickListener(view -> {
                    CharSequence now = view.getContentDescription();
                    if (now == null || now.length() == 0) return false;
                    Toast.makeText(view.getContext(), now, Toast.LENGTH_SHORT).show();
                    return true;
                });
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) addTooltips(g.getChildAt(i));
        }
    }
}
