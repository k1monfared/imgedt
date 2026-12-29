package com.imgedt.app.gallery;

import com.imgedt.editor.Label;
import com.imgedt.editor.MetadataState;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.imgedt.editor.Ui;

/**
 * A square grid cell: the thumbnail, a small pencil mark on photos edited in the app,
 * and a numbered selection circle, which shows only once a photo is picked.
 */
public final class PhotoCell extends FrameLayout {

    public final ImageView image;
    public final TextView check;
    private final View dim;
    private final ImageView editedMark;
    private final ImageView metadataMark;
    private MetadataState.State metadata = MetadataState.State.ORIGINAL;
    private boolean selectable = true;
    private boolean edited;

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

        editedMark = new ImageView(context);
        editedMark.setImageResource(com.imgedt.editor.R.drawable.ic_tab_draw);
        editedMark.setColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
        int markPad = Ui.dp(context, 3);
        editedMark.setPadding(markPad, markPad, markPad, markPad);
        editedMark.setBackground(Ui.circle(0x99000000, 0, 0));
        editedMark.setVisibility(GONE);
        int mark = Ui.dp(context, 20);
        LayoutParams markLp = new LayoutParams(mark, mark, Gravity.BOTTOM | Gravity.START);
        markLp.leftMargin = Ui.dp(context, 5);
        markLp.bottomMargin = Ui.dp(context, 5);
        addView(editedMark, markLp);

        // Top left: a broom for erased metadata, crossed paths for scrambled.
        metadataMark = new ImageView(context);
        metadataMark.setPadding(markPad, markPad, markPad, markPad);
        metadataMark.setBackground(Ui.circle(0x99000000, 0, 0));
        metadataMark.setVisibility(GONE);
        LayoutParams metaLp = new LayoutParams(mark, mark, Gravity.TOP | Gravity.START);
        metaLp.leftMargin = Ui.dp(context, 5);
        metaLp.topMargin = Ui.dp(context, 5);
        addView(metadataMark, metaLp);

        // Bottom right: the color of the album the photo is in, in All photos.
        albumDot = new View(context);
        albumDot.setVisibility(GONE);
        int dot = Ui.dp(context, 12);
        LayoutParams dotLp = new LayoutParams(dot, dot, Gravity.BOTTOM | Gravity.END);
        dotLp.rightMargin = Ui.dp(context, 6);
        dotLp.bottomMargin = Ui.dp(context, 6);
        addView(albumDot, dotLp);

        int size = Ui.dp(context, 24);
        int pad = Ui.dp(context, 6);
        check = new Label(context);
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

    private final View albumDot;

    /** A small dot in the color of the photo's album; 0 for none. */
    public void setAlbumColor(int color) {
        albumDot.setVisibility(color != 0 ? VISIBLE : GONE);
        if (color != 0) albumDot.setBackground(Ui.circle(color, 0xCC000000, Ui.dp(getContext(), 1.5f)));
    }

    /** Shows the pencil mark for a photo that was edited and saved in the app. */
    public void setEdited(boolean e) {
        edited = e;
        editedMark.setVisibility(e ? VISIBLE : GONE);
        updateDescription();
    }

    public void setMetadataState(MetadataState.State state) {
        metadata = state;
        metadataMark.setVisibility(state == MetadataState.State.ORIGINAL ? GONE : VISIBLE);
        if (state != MetadataState.State.ORIGINAL) {
            metadataMark.setImageResource(state == MetadataState.State.ERASED
                    ? com.imgedt.editor.R.drawable.ic_meta_erased
                    : com.imgedt.editor.R.drawable.ic_meta_scrambled);
        }
        updateDescription();
    }

    /** The selection circle shows only while picking photos. */
    public void setSelectable(boolean s) {
        selectable = s;
        checkArea().setVisibility(s ? VISIBLE : GONE);
    }

    private int number;

    private void updateDescription() {
        String base = number > 0 ? "Selected, number " + number : edited ? "Edited photo" : "Photo";
        if (metadata == MetadataState.State.ERASED) base += ", metadata erased";
        else if (metadata == MetadataState.State.SCRAMBLED) base += ", metadata scrambled";
        setContentDescription(base);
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
            this.number = number;
            updateDescription();
        } else {
            check.setText("");
            check.setBackground(Ui.circle(0x33000000, Color.WHITE, stroke));
            dim.setVisibility(GONE);
            image.setScaleX(1f);
            image.setScaleY(1f);
            this.number = 0;
            updateDescription();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    }
}
