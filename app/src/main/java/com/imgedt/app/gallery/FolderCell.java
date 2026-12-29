package com.imgedt.app.gallery;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.imgedt.app.R;
import com.imgedt.editor.Label;
import com.imgedt.editor.Ui;

/** A folder's tile: its newest photo, with a folder mark, its name and how many it holds. */
public final class FolderCell extends FrameLayout {

    public final ImageView image;
    private final TextView name;
    private final ImageView check;
    private final ImageView mark;

    public FolderCell(Context context) {
        super(context);
        setBackgroundColor(0xFF1E1E1E);

        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(image, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout band = new LinearLayout(context);
        band.setGravity(Gravity.CENTER_VERTICAL);
        band.setBackgroundColor(0xCC000000);
        band.setPadding(Ui.dp(context, 6), 0, Ui.dp(context, 6), 0);
        mark = new ImageView(context);
        mark.setImageResource(R.drawable.ic_folder);
        mark.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        band.addView(mark, new LinearLayout.LayoutParams(Ui.dp(context, 16), Ui.dp(context, 16)));
        name = new Label(context);
        name.setTextColor(Color.WHITE);
        name.setTextSize(12);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(Ui.dp(context, 6), 0, 0, 0);
        band.addView(name);
        addView(band, new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 28), Gravity.BOTTOM));

        int size = Ui.dp(context, 24);
        int pad = Ui.dp(context, 6);
        check = new ImageView(context);
        check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        check.setPadding(Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4));
        LayoutParams lp = new LayoutParams(size, size, Gravity.TOP | Gravity.END);
        lp.topMargin = pad;
        lp.rightMargin = pad;
        // A bigger touch area around the small circle, as on the photos
        FrameLayout hit = new FrameLayout(context);
        hit.addView(check, lp);
        addView(hit, new LayoutParams(size + pad * 4, size + pad * 4, Gravity.TOP | Gravity.END));
    }

    /** Hit area of the selection circle, for its own click listener. */
    public View checkArea() {
        return (View) check.getParent();
    }

    /**
     * The circle shows only while picking. It is ticked when every photo here is picked.
     */
    public void setPicked(boolean selecting, boolean all) {
        checkArea().setVisibility(selecting ? VISIBLE : GONE);
        check.setImageResource(all ? com.imgedt.editor.R.drawable.ic_done : 0);
        check.setBackground(Ui.circle(all ? Ui.ACCENT : 0x33000000, Color.WHITE, Ui.dp(getContext(), 2)));
        checkArea().setContentDescription(all ? "Album selected" : "Select this album");
    }

    /** The album's color on its folder mark, matching the dots in All photos; 0 for the usual blue. */
    public void setColor(int color) {
        mark.setColorFilter(color != 0 ? color : Ui.ACCENT, PorterDuff.Mode.SRC_IN);
    }

    public void show(String folder, int count) {
        name.setText(folder + "  " + count);
        setContentDescription("Folder " + folder + ", " + count + " photos");
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    }
}
