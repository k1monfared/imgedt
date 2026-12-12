package com.imgedt.app.gallery;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.imgedt.editor.Ui;

/** A square grid cell: the thumbnail plus Telegram's numbered selection circle. */
public final class PhotoCell extends FrameLayout {

    public final ImageView image;
    public final TextView check;
    private final View dim;

    public PhotoCell(Context context) {
        super(context);
        setBackgroundColor(0xFF1E1E1E);

        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(image, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        dim = new View(context);
        dim.setBackgroundColor(0x55000000);
        dim.setVisibility(GONE);
        addView(dim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        int size = Ui.dp(context, 24);
        int pad = Ui.dp(context, 6);
        check = new TextView(context);
        check.setGravity(Gravity.CENTER);
        check.setTextColor(Color.WHITE);
        check.setTextSize(12);
        check.setTypeface(Typeface.DEFAULT_BOLD);
        LayoutParams lp = new LayoutParams(size, size, Gravity.TOP | Gravity.END);
        lp.topMargin = pad;
        lp.rightMargin = pad;
        // A bigger touch area around the small circle
        FrameLayout hit = new FrameLayout(context);
        hit.addView(check, lp);
        addView(hit, new LayoutParams(size + pad * 4, size + pad * 4, Gravity.TOP | Gravity.END));
        setNumber(0);
    }

    /** Hit area of the selection circle, for its own click listener. */
    public View checkArea() {
        return (View) check.getParent();
    }

    /** 0 shows an empty circle; 1 and up show the pick number. */
    public void setNumber(int number) {
        int stroke = Ui.dp(getContext(), 2);
        if (number > 0) {
            check.setText(String.valueOf(number));
            check.setBackground(Ui.circle(Ui.ACCENT, Color.WHITE, stroke));
            dim.setVisibility(VISIBLE);
            image.setScaleX(0.88f);
            image.setScaleY(0.88f);
            setContentDescription("Selected, number " + number);
        } else {
            check.setText("");
            check.setBackground(Ui.circle(0x33000000, Color.WHITE, stroke));
            dim.setVisibility(GONE);
            image.setScaleX(1f);
            image.setScaleY(1f);
            setContentDescription("Photo");
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    }
}
