package com.imgedt.editor.ocr;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Text from the photo. Read the whole photo, or draw boxes around text, turned to
 * follow slanted lines, and read them. Each reading is copied, shown in a list where
 * each part can be copied alone, and kept with the photo, where it can be read again,
 * changed, copied or deleted. Two fingers zoom in for small text.
 */
public class OcrActivity extends Activity {

    /** The photo whose texts are kept. Without it, nothing is kept. */
    public static final String EXTRA_PHOTO = "com.imgedt.editor.ocr.PHOTO";
    /** Opens with the kept texts showing. */
    public static final String EXTRA_SHOW_TEXTS = "com.imgedt.editor.ocr.SHOW_TEXTS";

    /** Longest side of the picture drawn on screen; the boxes are measured on the full one. */
    private static final int SHOWN_SIDE = 2048;

    private Bitmap photo;
    private Uri photoUri;
    private OcrView view;
    private ImageView readBox, removeBox, addBox, savedButton;
    private TextView savedCount;
    private LinearLayout resultList, savedList;
    private TextView resultTitle, savedTitle;
    private View resultSheet, savedSheet, busyShield;
    private ProgressBar progress;
    private boolean busy;
    /** Goes up with each reading, so a reading that was left behind is ignored. */
    private int run;
    /** What the last reading found, in its order, for Copy all. */
    private final List<String> lastTexts = new ArrayList<>();
    private List<OcrStore.Reading> saved = new ArrayList<>();
    private final List<EditText> savedFields = new ArrayList<>();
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
        photoUri = getIntent().getParcelableExtra(EXTRA_PHOTO);
        if (photoUri != null) saved = OcrStore.load(this, photoUri);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        int barHeight = dp(56);

        view = new OcrView(this);
        view.setPhoto(shownCopy(photo), photo.getWidth(), photo.getHeight());
        view.setListener((count, active) -> updateButtons());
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
        Ui.addSpacer(top);
        savedCount = new Label(this);
        savedCount.setTextColor(0xCCFFFFFF);
        savedCount.setTextSize(13);
        top.addView(savedCount);
        savedButton = Ui.iconButton(this, R.drawable.ic_texts);
        savedButton.setContentDescription("Texts kept with this photo");
        savedButton.setOnClickListener(v -> showSaved(savedSheet.getVisibility() != View.VISIBLE));
        top.addView(savedButton, new LinearLayout.LayoutParams(dp(56), dp(48)));
        if (photoUri == null) {
            savedButton.setVisibility(View.GONE);
            savedCount.setVisibility(View.GONE);
        }
        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), Gravity.TOP));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Ui.PANEL);
        removeBox = button(bar, R.drawable.ic_delete, "Remove this box", v -> {
            view.removeActive();
            view.setFound(null);
        });
        addBox = button(bar, R.drawable.ic_add, "Add another box", v -> {
            view.startAnother();
            Toast.makeText(this, "Drag over the next text", Toast.LENGTH_SHORT).show();
        });
        readBox = button(bar, R.drawable.ic_ocr_box, "Read the text in the boxes", v -> readBoxes());
        button(bar, R.drawable.ic_ocr_page, "Read the whole photo", v -> read(null));
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight, Gravity.BOTTOM));

        resultSheet = buildResultSheet();
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        sheetLp.bottomMargin = barHeight;
        resultSheet.setVisibility(View.GONE);
        root.addView(resultSheet, sheetLp);

        savedSheet = buildSavedSheet();
        FrameLayout.LayoutParams savedLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getResources().getDisplayMetrics().heightPixels * 11 / 20,
                Gravity.BOTTOM);
        savedSheet.setVisibility(View.GONE);
        root.addView(savedSheet, savedLp);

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
        if (photoUri != null && getIntent().getBooleanExtra(EXTRA_SHOW_TEXTS, false)) showSaved(true);
    }

    private ImageView button(LinearLayout bar, int icon, String name, View.OnClickListener l) {
        ImageView b = Ui.iconButton(this, icon);
        b.setContentDescription(name);
        b.setOnClickListener(l);
        bar.addView(b, new LinearLayout.LayoutParams(dp(64), dp(48)));
        return b;
    }

    // ------------------------------------------------------------ result sheet

    private View buildResultSheet() {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(0xF0161618);
        LinearLayout row = header();
        resultTitle = title(row);
        ImageView copyAll = Ui.iconButton(this, R.drawable.ic_copy);
        copyAll.setContentDescription("Copy all of it");
        copyAll.setOnClickListener(v -> copy(OcrText.lines(lastTexts)));
        row.addView(copyAll, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ImageView hide = Ui.iconButton(this, R.drawable.ic_close);
        hide.setContentDescription("Hide the text");
        hide.setOnClickListener(v -> resultSheet.setVisibility(View.GONE));
        row.addView(hide, new LinearLayout.LayoutParams(dp(48), dp(48)));
        sheet.addView(row);
        resultList = new LinearLayout(this);
        resultList.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(limited(resultList, 2, 5), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sheet;
    }

    private void showResult(List<Found> results) {
        List<float[]> quads = new ArrayList<>();
        lastTexts.clear();
        resultList.removeAllViews();
        int n = 0;
        for (Found f : results) {
            quads.addAll(f.quads);
            n++;
            if (f.text.isEmpty()) {
                if (results.size() > 1) addResultRow(n, "No text found", false);
                continue;
            }
            lastTexts.add(f.text);
            addResultRow(results.size() > 1 ? n : 0, f.text, true);
        }
        view.setFound(quads);
        if (lastTexts.isEmpty()) {
            resultSheet.setVisibility(View.GONE);
            Toast.makeText(this, "No text found", Toast.LENGTH_SHORT).show();
            return;
        }
        resultTitle.setText(lastTexts.size() == 1 ? "Copied" : "Copied, " + lastTexts.size() + " parts");
        showSaved(false);
        resultSheet.setVisibility(View.VISIBLE);
        copy(OcrText.lines(lastTexts));
    }

    private void addResultRow(int number, String text, boolean found) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(4), dp(4), dp(4));
        if (number > 0) row.addView(badge(number));
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(found ? Color.WHITE : 0x99FFFFFF);
        t.setTextSize(15);
        t.setTextIsSelectable(found);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (found) {
            ImageView copy = Ui.iconButton(this, R.drawable.ic_copy);
            copy.setContentDescription("Copy this part");
            copy.setOnClickListener(v -> copy(text));
            row.addView(copy, new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        resultList.addView(row);
    }

    // ------------------------------------------------------------- kept texts

    private View buildSavedSheet() {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(0xF8161618);
        LinearLayout row = header();
        savedTitle = title(row);
        ImageView copyAll = Ui.iconButton(this, R.drawable.ic_copy);
        copyAll.setContentDescription("Copy all kept texts");
        copyAll.setOnClickListener(v -> {
            keepEdits();
            List<String> all = new ArrayList<>();
            for (OcrStore.Reading r : saved) all.add(r.text);
            copy(OcrText.lines(all));
        });
        row.addView(copyAll, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ImageView hide = Ui.iconButton(this, R.drawable.ic_close);
        hide.setContentDescription("Hide the kept texts");
        hide.setOnClickListener(v -> showSaved(false));
        row.addView(hide, new LinearLayout.LayoutParams(dp(48), dp(48)));
        sheet.addView(row);
        ScrollView scroll = new ScrollView(this);
        savedList = new LinearLayout(this);
        savedList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(savedList);
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return sheet;
    }

    private void showSaved(boolean show) {
        if (!show) {
            if (savedSheet.getVisibility() == View.VISIBLE) keepEdits();
            savedSheet.setVisibility(View.GONE);
            view.setHighlight(null);
            Ui.tint(savedButton, false);
            return;
        }
        resultSheet.setVisibility(View.GONE);
        fillSaved();
        savedSheet.setVisibility(View.VISIBLE);
        Ui.tint(savedButton, true);
    }

    private void fillSaved() {
        savedList.removeAllViews();
        savedFields.clear();
        savedTitle.setText(saved.isEmpty() ? "No texts kept yet" : "Kept with this photo: " + saved.size());
        DateFormat when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        for (int i = 0; i < saved.size(); i++) {
            final OcrStore.Reading r = saved.get(i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(16), dp(6), dp(4), dp(6));
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new Label(this);
            label.setText(when.format(new Date(r.time)) + (r.box == null ? ", whole photo" : ""));
            label.setTextColor(0x99FFFFFF);
            label.setTextSize(12);
            head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (r.box != null) {
                ImageView show = Ui.iconButton(this, R.drawable.ic_ocr_box);
                show.setContentDescription("Show where on the photo");
                show.setOnClickListener(v -> view.setHighlight(r.quadFor(photo.getWidth())));
                head.addView(show, new LinearLayout.LayoutParams(dp(44), dp(40)));
            }
            ImageView copy = Ui.iconButton(this, R.drawable.ic_copy);
            copy.setContentDescription("Copy this text");
            head.addView(copy, new LinearLayout.LayoutParams(dp(44), dp(40)));
            ImageView delete = Ui.iconButton(this, R.drawable.ic_delete);
            delete.setContentDescription("Delete this text");
            delete.setOnClickListener(v -> {
                keepEdits();
                saved.remove(r);
                store();
                view.setHighlight(null);
                fillSaved();
                updateButtons();
            });
            head.addView(delete, new LinearLayout.LayoutParams(dp(44), dp(40)));
            item.addView(head);
            EditText field = new EditText(this);
            field.setText(r.text);
            field.setTextColor(Color.WHITE);
            field.setTextSize(15);
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            field.setBackground(Ui.rounded(0x22FFFFFF, dp(8)));
            field.setPadding(dp(10), dp(8), dp(10), dp(8));
            field.setOnFocusChangeListener((v, has) -> {
                if (has) view.setHighlight(r.quadFor(photo.getWidth()));
                else keepEdits();
            });
            copy.setOnClickListener(v -> copy(field.getText().toString()));
            field.setTag(r);
            savedFields.add(field);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.rightMargin = dp(12);
            item.addView(field, flp);
            savedList.addView(item);
        }
    }

    /** Puts what was typed into the kept texts and writes them if anything changed. */
    private void keepEdits() {
        boolean changed = false;
        for (EditText f : savedFields) {
            OcrStore.Reading r = (OcrStore.Reading) f.getTag();
            String now = f.getText().toString();
            if (!now.equals(r.text)) {
                r.text = now;
                changed = true;
            }
        }
        if (changed) store();
    }

    private void store() {
        if (photoUri == null) return;
        try {
            OcrStore.save(this, photoUri, saved);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't keep the texts", Toast.LENGTH_SHORT).show();
        }
    }

    // ----------------------------------------------------------------- reading

    /** What one box (or the whole photo) gave. */
    private static final class Found {
        final TextBox box;
        final String text;
        final List<float[]> quads = new ArrayList<>();

        Found(TextBox box, OcrEngine.Result r) {
            this.box = box;
            text = r.text;
            for (OcrEngine.Block b : r.blocks) quads.add(b.quad);
        }
    }

    private void readBoxes() {
        List<TextBox> boxes = view.getBoxes();
        if (boxes.isEmpty()) {
            Toast.makeText(this, "Drag over some text to put a box around it", Toast.LENGTH_SHORT).show();
            return;
        }
        read(boxes);
    }

    /** Reads each box in turn, or the whole photo when {@code boxes} is null. */
    private void read(final List<TextBox> boxes) {
        if (busy) return;
        keepEdits();
        setBusy(true);
        final int mine = ++run;
        final Context app = getApplicationContext();
        final Bitmap source = photo;
        new Thread(() -> {
            List<Found> results = new ArrayList<>();
            String error = null;
            try {
                if (!OcrEngine.available()) {
                    error = "Reading text isn't available on this phone";
                } else if (boxes == null) {
                    results.add(new Found(null, OcrEngine.read(app, source, null)));
                } else {
                    for (TextBox b : boxes) {
                        if (mine != run) return;
                        results.add(new Found(b, OcrEngine.read(app, source, b)));
                    }
                }
            } catch (Throwable t) {
                error = "Couldn't read the text";
            }
            final String err = error;
            main.post(() -> {
                if (mine != run || isFinishing()) return;
                setBusy(false);
                if (err != null) {
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                    return;
                }
                keep(results);
                showResult(results);
            });
        }, "ImgEdtOcr").start();
    }

    /** Keeps what was found with the photo. */
    private void keep(List<Found> results) {
        if (photoUri == null) return;
        long now = System.currentTimeMillis();
        for (Found f : results) {
            if (f.text.isEmpty()) continue;
            saved.add(new OcrStore.Reading(now + saved.size(), now, f.text, f.box,
                    photo.getWidth(), photo.getHeight()));
        }
        store();
        updateButtons();
    }

    // ------------------------------------------------------------------ helpers

    private void updateButtons() {
        int count = view.getBoxes().size();
        boolean hasBox = count > 0;
        readBox.setEnabled(hasBox);
        readBox.setAlpha(hasBox ? 1f : 0.35f);
        removeBox.setVisibility(view.getActive() >= 0 ? View.VISIBLE : View.INVISIBLE);
        addBox.setVisibility(view.getActive() >= 0 ? View.VISIBLE : View.INVISIBLE);
        readBox.setContentDescription(count > 1 ? "Read the text in the " + count + " boxes" : "Read the text in the box");
        savedCount.setText(saved.isEmpty() ? "" : String.valueOf(saved.size()));
    }

    private LinearLayout header() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView title(LinearLayout row) {
        TextView title = new Label(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setPadding(dp(16), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return title;
    }

    private TextView badge(int n) {
        TextView b = new Label(this);
        b.setText(String.valueOf(n));
        b.setTextColor(Color.BLACK);
        b.setTextSize(12);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.circle(Color.WHITE, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    /** A scroll view as tall as its content, up to {@code num / den} of the screen. */
    private ScrollView limited(View content, int num, int den) {
        final int max = getResources().getDisplayMetrics().heightPixels * num / den;
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(content);
        return scroll;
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
    protected void onPause() {
        super.onPause();
        if (savedSheet != null && savedSheet.getVisibility() == View.VISIBLE) keepEdits();
    }

    @Override
    public void onBackPressed() {
        if (busy) {
            run++;
            setBusy(false);
        } else if (savedSheet.getVisibility() == View.VISIBLE) {
            showSaved(false);
        } else if (resultSheet.getVisibility() == View.VISIBLE) {
            resultSheet.setVisibility(View.GONE);
        } else if (view.getZoom() > 1f) {
            view.resetZoom();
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
