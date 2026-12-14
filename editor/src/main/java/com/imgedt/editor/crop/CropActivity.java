package com.imgedt.editor.crop;

import com.imgedt.editor.Label;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.EditSession;
import com.imgedt.editor.ImageUtils;
import com.imgedt.editor.R;
import com.imgedt.editor.Ui;

/**
 * Crop, straighten, rotate and mirror. Shows the session's preview (with
 * adjustments and drawings) and applies the result to the full-size photo and
 * its drawing layer, so nothing loses resolution.
 */
public class CropActivity extends Activity {

    private CropView cropView;
    private CropAreaView areaView;
    private CropRotationWheel rotationWheel;
    private ImageView expandBtn, mirrorBtn, flipBtn, rotateBtn;
    private LinearLayout aspectRow;
    private Bitmap displayBitmap;
    private EditSession session;

    /** 0 = free, -1 = the photo's own shape, otherwise width / height. */
    static final String[] ASPECT_NAMES = {
            "Free", "Original", "Square", "3:2", "2:3", "4:3", "3:4", "5:4", "4:5", "7:5", "5:7", "16:9", "9:16"};
    static final float[] ASPECT_RATIOS = {
            0, -1, 1f, 3f / 2f, 2f / 3f, 4f / 3f, 3f / 4f, 5f / 4f, 4f / 5f, 7f / 5f, 5f / 7f, 16f / 9f, 9f / 16f};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);

        session = EditSession.get();
        if (session == null || session.base == null) {
            finish();
            return;
        }
        displayBitmap = session.preview != null ? session.preview : session.base;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        int panelHeight = dp(64 + 36 + 48);

        cropView = new CropView(this);
        FrameLayout.LayoutParams cropLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cropLp.bottomMargin = panelHeight;
        root.addView(cropView, cropLp);

        areaView = new CropAreaView(this);
        FrameLayout.LayoutParams areaLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        areaLp.bottomMargin = panelHeight;
        root.addView(areaView, areaLp);

        cropView.setAreaView(areaView);
        areaView.setListener((cropRect, finished) -> {
            if (finished) {
                cropView.getState().updateMinimumScale(cropRect);
            }
        });

        LinearLayout bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundColor(Ui.PANEL);
        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight);
        bottomLp.gravity = Gravity.BOTTOM;
        root.addView(bottomPanel, bottomLp);

        // Flips at the left of the wheel, rotate at the right.
        FrameLayout wheelRow = new FrameLayout(this);
        rotationWheel = new CropRotationWheel(this);
        rotationWheel.setListener(new CropRotationWheel.Listener() {
            @Override
            public void onRotationChanged(float angle) {
                areaView.showGuides(true, true);
                cropView.setFreeRotation(angle);
            }

            @Override
            public void onRotationEnded(float angle) {
                areaView.showGuides(false, false);
                cropView.setFreeRotation(angle);
            }
        });
        FrameLayout.LayoutParams wheelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // Room for the two flips on one side, and the same on the other to stay centred.
        wheelLp.leftMargin = wheelLp.rightMargin = dp(96);
        wheelRow.addView(rotationWheel, wheelLp);

        mirrorBtn = flipButton(R.drawable.ic_crop_mirror, "Flip left to right", () -> cropView.flipHorizontal());
        wheelRow.addView(mirrorBtn, new FrameLayout.LayoutParams(dp(48), dp(64),
                Gravity.LEFT | Gravity.CENTER_VERTICAL));
        flipBtn = flipButton(R.drawable.ic_crop_flip, "Flip top to bottom", () -> cropView.flipVertical());
        FrameLayout.LayoutParams flipLp = new FrameLayout.LayoutParams(dp(48), dp(64),
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        flipLp.leftMargin = dp(48);
        wheelRow.addView(flipBtn, flipLp);

        ImageView rotate90Btn = Ui.iconButton(this, R.drawable.ic_crop_rotate);
        rotate90Btn.setContentDescription("Rotate 90 degrees");
        rotate90Btn.setOnClickListener(v -> {
            cropView.rotate90(-90);
            rotationWheel.setAngle(0);
            refreshWheelButtons();
        });
        this.rotateBtn = rotate90Btn;
        wheelRow.addView(rotate90Btn, new FrameLayout.LayoutParams(dp(70), dp(64),
                Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        bottomPanel.addView(wheelRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        HorizontalScrollView aspectScroll = new HorizontalScrollView(this);
        aspectScroll.setHorizontalScrollBarEnabled(false);
        aspectRow = new LinearLayout(this);
        aspectRow.setOrientation(LinearLayout.HORIZONTAL);
        aspectRow.setGravity(Gravity.CENTER_VERTICAL);
        aspectRow.setPadding(dp(8), 0, dp(8), 0);
        for (int i = 0; i < ASPECT_NAMES.length; i++) {
            final int index = i;
            TextView btn = new Label(this);
            btn.setText(ASPECT_NAMES[i]);
            btn.setTextColor(i == 0 ? Ui.ACCENT : Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(10), 0, dp(10), 0);
            btn.setOnClickListener(v -> selectAspect(index));
            aspectRow.addView(btn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        aspectScroll.addView(aspectRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bottomPanel.addView(aspectScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));

        // Bottom bar as in the editor: cancel at the left, done at the right.
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView cancelBtn = Ui.iconButton(this, R.drawable.ic_close);
        cancelBtn.setContentDescription("Cancel");
        cancelBtn.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        actionRow.addView(cancelBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        Ui.addSpacer(actionRow);

        expandBtn = Ui.iconButton(this, R.drawable.ic_expand);
        expandBtn.setContentDescription("Allow empty areas");
        expandBtn.setOnClickListener(v -> {
            boolean allow = !cropView.getAllowBlackAreas();
            cropView.setAllowBlackAreas(allow);
            Ui.tint(expandBtn, allow);
        });
        actionRow.addView(expandBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));

        ImageView resetBtn = Ui.iconButton(this, R.drawable.ic_crop_reset);
        resetBtn.setContentDescription("Reset");
        resetBtn.setOnClickListener(v -> resetAll());
        actionRow.addView(resetBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        Ui.addSpacer(actionRow);

        ImageView doneBtn = Ui.iconButton(this, R.drawable.ic_done);
        doneBtn.setContentDescription("Done");
        doneBtn.setColorFilter(Ui.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        doneBtn.setOnClickListener(v -> applyCrop());
        actionRow.addView(doneBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));

        bottomPanel.addView(actionRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        setContentView(root);
        Ui.padForSystemBars(root);

        cropView.setBitmap(displayBitmap);
        root.post(() -> {
            areaView.calculateInitialRect(photoAspect());
            cropView.resetToFit(areaView.getCropRect());
        });
    }

    private ImageView flipButton(int icon, String name, Runnable flip) {
        ImageView button = Ui.iconButton(this, icon);
        button.setContentDescription(name);
        button.setOnClickListener(v -> {
            flip.run();
            CropState s = cropView.getState();
            if (s != null) rotationWheel.setAngle(s.rotation); // the tilt flips too
            refreshWheelButtons();
        });
        return button;
    }

    private float photoAspect() {
        CropState s = cropView.getState();
        if (s == null) return (float) displayBitmap.getWidth() / displayBitmap.getHeight();
        return s.getOrientedWidth() / s.getOrientedHeight();
    }

    private void selectAspect(int index) {
        float ratio = ASPECT_RATIOS[index];
        if (ratio < 0) ratio = photoAspect();
        areaView.setLockedAspectRatio(ratio);
        areaView.calculateInitialRect(ratio > 0 ? ratio : photoAspect());
        RectF cropRect = areaView.getCropRect();
        rotationWheel.setAngle(0); // a new shape starts level
        cropView.resetToFit(cropRect);
        for (int i = 0; i < aspectRow.getChildCount(); i++) {
            ((TextView) aspectRow.getChildAt(i)).setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
    }

    private void resetAll() {
        rotationWheel.setAngle(0);
        cropView.setAllowBlackAreas(false);
        Ui.tint(expandBtn, false);
        CropState s = cropView.getState();
        if (s != null) {
            s.orientation = 0;
            s.mirrored = false;
            s.flippedH = s.flippedV = false;
            s.quarterTurns = 0;
        }
        selectAspect(0);
        refreshWheelButtons();
    }

    /** Flip and rotate turn blue while they are in effect. */
    private void refreshWheelButtons() {
        CropState s = cropView.getState();
        Ui.tint(mirrorBtn, s != null && s.flippedH);
        Ui.tint(flipBtn, s != null && s.flippedV);
        Ui.tint(rotateBtn, s != null && s.quarterTurns != 0);
    }

    private void applyCrop() {
        if (!cropView.hasChanges()) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        try {
            Bitmap newBase = cropView.cropBitmap(session.base, Color.BLACK, ImageUtils.MAX_SIDE);
            Bitmap newOverlay = session.overlay != null
                    ? cropView.cropBitmap(session.overlay, 0, ImageUtils.MAX_SIDE) : null;
            if (newBase == null) {
                Toast.makeText(this, "Couldn't crop the photo", Toast.LENGTH_SHORT).show();
                return;
            }
            if (newOverlay != null
                    && (newOverlay.getWidth() != newBase.getWidth() || newOverlay.getHeight() != newBase.getHeight())) {
                Bitmap fixed = Bitmap.createScaledBitmap(newOverlay, newBase.getWidth(), newBase.getHeight(), true);
                newOverlay.recycle();
                newOverlay = fixed;
            }
            session.setBase(newBase);
            session.setOverlay(newOverlay);
            session.dirty = true;
            setResult(RESULT_OK);
            finish();
        } catch (OutOfMemoryError e) {
            Toast.makeText(this, "Not enough memory to crop this photo", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
