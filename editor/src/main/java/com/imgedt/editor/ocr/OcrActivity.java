package com.imgedt.editor.ocr;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.EditSession;
import com.imgedt.editor.Label;
import com.imgedt.editor.R;
import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Text from the photo. Read the whole photo, or draw a box around some text, turn it
 * to match a slanted line, and read only that. The text is copied and shown, so parts
 * of it can be selected too. It works on the photo as the editor shows it.
 */
public class OcrActivity extends Activity {

    /** Longest side of the picture drawn on screen; the box is measured on the full one. */
    private static final int SHOWN_SIDE = 2048;

    private Bitmap photo;
    private OcrView view;
    private ImageView readBox, clearBox;
    private TextView hint, resultText;
    private View resultSheet, busyShield;
    private ProgressBar progress;
    private boolean busy;
    /** Goes up with each reading, so a reading that was left behind is ignored. */
    private int run;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);
        EditSession session = EditSession.get();
        photo = session == null ? null : session.preview;
        if (photo == null) {
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        int barHeight = dp(56);

        view = new OcrView(this);
        view.setPhoto(shownCopy(photo), photo.getWidth(), photo.getHeight());
        view.setListener(b -> updateButtons());
        FrameLayout.LayoutParams viewLp = matchParent();
        viewLp.topMargin = dp(48);
        viewLp.bottomMargin = barHeight;
        root.addView(view, viewLp);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView close = Ui.iconButton(this, R.drawable.ic_close);
        close.setContentDescription("Close");
        close.setOnClickListener(v -> finish());
        top.addView(close, new LinearLayout.LayoutParams(dp(56), dp(48)));
        hint = new Label(this);
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(13);
        top.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), Gravity.TOP));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Ui.PANEL);
        clearBox = Ui.iconButton(this, R.drawable.ic_crop_reset);
        clearBox.setContentDescription("Clear the box");
        clearBox.setOnClickListener(v -> {
            view.setBox(null);
            view.setFound(null);
        });
        bar.addView(clearBox, new LinearLayout.LayoutParams(dp(64), dp(48)));
        ImageView readAll = Ui.iconButton(this, R.drawable.ic_ocr_page);
        readAll.setContentDescription("Read the whole photo");
        readAll.setOnClickListener(v -> read(null));
        bar.addView(readAll, new LinearLayout.LayoutParams(dp(64), dp(48)));
        readBox = Ui.iconButton(this, R.drawable.ic_ocr_box);
        readBox.setContentDescription("Read the text in the box");
        readBox.setOnClickListener(v -> read(view.getBox()));
        bar.addView(readBox, new LinearLayout.LayoutParams(dp(64), dp(48)));
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight, Gravity.BOTTOM));

        resultSheet = buildResultSheet();
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        sheetLp.bottomMargin = barHeight;
        resultSheet.setVisibility(View.GONE);
        root.addView(resultSheet, sheetLp);

        busyShield = new View(this);
        busyShield.setBackgroundColor(0x66000000);
        busyShield.setClickable(true);
        busyShield.setVisibility(View.GONE);
        root.addView(busyShield, matchParent());
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        root.addView(progress, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));

        setContentView(root);
        Ui.installTooltips(root);
        Ui.padForSystemBars(root);
        updateButtons();
    }

    private View buildResultSheet() {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(0xF0161618);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new Label(this);
        title.setText("Copied");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setPadding(dp(16), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView copy = Ui.iconButton(this, R.drawable.ic_copy);
        copy.setContentDescription("Copy the text");
        copy.setOnClickListener(v -> copy(resultText.getText().toString()));
        row.addView(copy, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ImageView hide = Ui.iconButton(this, R.drawable.ic_close);
        hide.setContentDescription("Hide the text");
        hide.setOnClickListener(v -> resultSheet.setVisibility(View.GONE));
        row.addView(hide, new LinearLayout.LayoutParams(dp(48), dp(48)));
        sheet.addView(row);

        // As tall as the text, up to two fifths of the screen, so a short find hides little.
        final int max = getResources().getDisplayMetrics().heightPixels * 2 / 5;
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        resultText = new TextView(this);
        resultText.setTextColor(Color.WHITE);
        resultText.setTextSize(15);
        resultText.setTextIsSelectable(true);
        resultText.setPadding(dp(16), 0, dp(16), dp(16));
        scroll.addView(resultText);
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sheet;
    }

    private void updateButtons() {
        boolean hasBox = view.getBox() != null;
        readBox.setEnabled(hasBox);
        readBox.setAlpha(hasBox ? 1f : 0.35f);
        clearBox.setVisibility(hasBox ? View.VISIBLE : View.INVISIBLE);
        hint.setText(hasBox
                ? "Turn the box with the round knob to follow the text"
                : "Drag over text to put a box around it");
    }

    private void read(final TextBox box) {
        if (busy) return;
        setBusy(true);
        final int mine = ++run;
        final Context app = getApplicationContext();
        final Bitmap source = photo;
        new Thread(() -> {
            OcrEngine.Result result = null;
            String error = null;
            try {
                if (!OcrEngine.available()) error = "Reading text isn't available on this phone";
                else result = OcrEngine.read(app, source, box);
            } catch (Throwable t) {
                error = "Couldn't read the text";
            }
            final OcrEngine.Result r = result;
            final String err = error;
            main.post(() -> {
                if (mine != run || isFinishing()) return;
                setBusy(false);
                if (err != null) {
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                    return;
                }
                showResult(r);
            });
        }, "ImgEdtOcr").start();
    }

    private void showResult(OcrEngine.Result r) {
        List<float[]> quads = new ArrayList<>();
        for (OcrEngine.Block b : r.blocks) quads.add(b.quad);
        view.setFound(quads);
        if (r.text.isEmpty()) {
            resultSheet.setVisibility(View.GONE);
            Toast.makeText(this, "No text found", Toast.LENGTH_SHORT).show();
            return;
        }
        resultText.setText(r.text);
        resultSheet.setVisibility(View.VISIBLE);
        copy(r.text);
    }

    private void copy(String text) {
        if (text == null || text.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("Text from photo", text));
        // Android 13 and later show their own note when something is copied.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Text copied", Toast.LENGTH_SHORT).show();
    }

    private void setBusy(boolean b) {
        busy = b;
        busyShield.setVisibility(b ? View.VISIBLE : View.GONE);
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onBackPressed() {
        if (busy) {
            run++;
            setBusy(false);
        } else if (resultSheet.getVisibility() == View.VISIBLE) {
            resultSheet.setVisibility(View.GONE);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void finish() {
        run++;
        super.finish();
        overridePendingTransition(0, 0);
    }

    private static Bitmap shownCopy(Bitmap b) {
        int side = Math.max(b.getWidth(), b.getHeight());
        if (side <= SHOWN_SIDE) return b;
        float s = (float) SHOWN_SIDE / side;
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)),
                Math.max(1, Math.round(b.getHeight() * s)), true);
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
