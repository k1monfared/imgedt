package com.imgedt.editor.crop;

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
    private ImageView expandBtn;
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
        int panelHeight = dp(164);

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

        rotationWheel = new CropRotationWheel(this);
        rotationWheel.setListener(new CropRotationWheel.Listener() {
            @Override
            public void onRotationChanged(float angle) {
                cropView.setFreeRotation(angle);
            }

            @Override
            public void onRotationEnded(float angle) {
                cropView.setFreeRotation(angle);
            }
        });
        bottomPanel.addView(rotationWheel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        HorizontalScrollView aspectScroll = new HorizontalScrollView(this);
        aspectScroll.setHorizontalScrollBarEnabled(false);
        aspectRow = new LinearLayout(this);
        aspectRow.setOrientation(LinearLayout.HORIZONTAL);
        aspectRow.setGravity(Gravity.CENTER_VERTICAL);
        aspectRow.setPadding(dp(8), dp(4), dp(8), dp(4));
        for (int i = 0; i < ASPECT_NAMES.length; i++) {
            final int index = i;
            TextView btn = new TextView(this);
            btn.setText(ASPECT_NAMES[i]);
            btn.setTextColor(i == 0 ? Ui.ACCENT : Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            btn.setPadding(dp(10), dp(6), dp(10), dp(6));
            btn.setOnClickListener(v -> selectAspect(index));
            aspectRow.addView(btn);
        }
        aspectScroll.addView(aspectRow);
        bottomPanel.addView(aspectScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER);
        actionRow.setPadding(dp(8), dp(4), dp(8), dp(12));

        TextView cancelBtn = Ui.textButton(this, "Cancel");
        cancelBtn.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        actionRow.addView(cancelBtn);
        Ui.addSpacer(actionRow);

        ImageView rotate90Btn = roundedIcon(R.drawable.ic_crop_rotate);
        rotate90Btn.setContentDescription("Rotate 90 degrees");
        rotate90Btn.setOnClickListener(v -> {
            cropView.rotate90(-90);
            rotationWheel.setRotation(0);
        });
        actionRow.addView(rotate90Btn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Ui.addSpacer(actionRow);

        ImageView mirrorBtn = roundedIcon(R.drawable.ic_crop_mirror);
        mirrorBtn.setContentDescription("Mirror");
        mirrorBtn.setOnClickListener(v -> cropView.mirror());
        actionRow.addView(mirrorBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Ui.addSpacer(actionRow);

        expandBtn = roundedIcon(R.drawable.ic_expand);
        expandBtn.setContentDescription("Allow empty areas");
        expandBtn.setOnClickListener(v -> {
            boolean allow = !cropView.getAllowBlackAreas();
            cropView.setAllowBlackAreas(allow);
            Ui.tint(expandBtn, allow);
        });
        actionRow.addView(expandBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Ui.addSpacer(actionRow);

        ImageView resetBtn = roundedIcon(R.drawable.ic_crop_reset);
        resetBtn.setContentDescription("Reset");
        resetBtn.setOnClickListener(v -> resetAll());
        actionRow.addView(resetBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Ui.addSpacer(actionRow);

        TextView doneBtn = Ui.textButton(this, "Done");
        doneBtn.setTextColor(Ui.ACCENT);
        doneBtn.setOnClickListener(v -> applyCrop());
        actionRow.addView(doneBtn);

        bottomPanel.addView(actionRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        Ui.padForSystemBars(root);

        cropView.setBitmap(displayBitmap);
        root.post(() -> {
            areaView.calculateInitialRect(photoAspect());
            cropView.resetToFit(areaView.getCropRect());
        });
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
        cropView.resetToFit(cropRect);
        for (int i = 0; i < aspectRow.getChildCount(); i++) {
            ((TextView) aspectRow.getChildAt(i)).setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
    }

    private void resetAll() {
        rotationWheel.setRotation(0);
        cropView.setAllowBlackAreas(false);
        Ui.tint(expandBtn, false);
        CropState s = cropView.getState();
        if (s != null) {
            s.orientation = 0;
            s.mirrored = false;
        }
        selectAspect(0);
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

    private ImageView roundedIcon(int res) {
        ImageView iv = Ui.iconButton(this, res);
        iv.setBackground(Ui.rounded(0x18FFFFFF, dp(6)));
        return iv;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
