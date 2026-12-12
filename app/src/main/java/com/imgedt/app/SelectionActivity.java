package com.imgedt.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.app.gallery.ThumbnailLoader;
import com.imgedt.editor.EditorActivity;
import com.imgedt.editor.ImageUtils;
import com.imgedt.editor.ShareIntents;
import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * The step between picking and sending, as in the original: look through the chosen
 * photos, edit any of them, drop some, then share them all at once or save the
 * edited ones.
 *
 * Also receives photos shared from other apps. One photo goes straight to the
 * editor; several open here.
 */
public class SelectionActivity extends Activity {

    public static final String EXTRA_URIS = "uris";

    private static final int REQUEST_EDIT = 1;
    private static final int REQUEST_SINGLE = 2;
    private static final int REQUEST_WRITE = 3;
    private static final String STATE_ORIGINALS = "originals";
    private static final String STATE_CURRENT = "current";
    private static final String STATE_INDEX = "index";
    private static final String STATE_SAVED = "saved";

    private final Handler main = new Handler(Looper.getMainLooper());
    private ArrayList<Uri> originals = new ArrayList<>();
    private ArrayList<Uri> current = new ArrayList<>();
    /** Edited versions already saved to the gallery, so Save doesn't copy them twice. */
    private ArrayList<Uri> saved = new ArrayList<>();
    private int index;
    private boolean busy;
    private int previewToken;
    private boolean singleMode;

    private ThumbnailLoader thumbs;
    private ImageView preview;
    private TextView position;
    private TextView saveButton;
    private TextView shareButton;
    private LinearLayout strip;
    private HorizontalScrollView stripScroll;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.setupFullscreen(this);
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setBackgroundColor(Color.BLACK);

        if (savedInstanceState != null) {
            originals = savedInstanceState.getParcelableArrayList(STATE_ORIGINALS);
            current = savedInstanceState.getParcelableArrayList(STATE_CURRENT);
            saved = savedInstanceState.getParcelableArrayList(STATE_SAVED);
            index = savedInstanceState.getInt(STATE_INDEX);
            singleMode = originals != null && originals.size() == 1 && isIncoming(getIntent());
        } else {
            ArrayList<Uri> given = getIntent().getParcelableArrayListExtra(EXTRA_URIS);
            List<Uri> uris = given != null ? given : ShareIntents.incoming(getIntent());
            originals = new ArrayList<>(uris);
            current = new ArrayList<>(uris);
        }
        if (originals == null || originals.isEmpty() || current == null
                || current.size() != originals.size()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (saved == null) saved = new ArrayList<>();
        index = Math.max(0, Math.min(index, current.size() - 1));

        if (savedInstanceState == null && originals.size() == 1 && isIncoming(getIntent())) {
            // One photo from another app: go straight to the editor. This screen stays
            // underneath so the read access the other app gave us lasts while editing.
            singleMode = true;
            Intent editor = editorIntent(originals.get(0), false);
            startActivityForResult(editor, REQUEST_SINGLE);
            return;
        }
        if (singleMode) return; // waiting for the editor to come back

        thumbs = new ThumbnailLoader(getContentResolver(), Ui.dp(this, 72));
        setContentView(buildLayout());
        rebuildStrip();
        show(index);
    }

    private static boolean isIncoming(Intent intent) {
        return intent != null && intent.getAction() != null
                && !intent.hasExtra(EXTRA_URIS);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putParcelableArrayList(STATE_ORIGINALS, originals);
        out.putParcelableArrayList(STATE_CURRENT, current);
        out.putParcelableArrayList(STATE_SAVED, saved);
        out.putInt(STATE_INDEX, index);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (thumbs != null) thumbs.shutdown();
        main.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------ layout

    private View buildLayout() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.BLACK);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Ui.PANEL);
        top.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        TextView close = Ui.textButton(this, getString(R.string.close));
        close.setOnClickListener(v -> onBackPressed());
        top.addView(close);
        position = new TextView(this);
        position.setTextColor(Color.WHITE);
        position.setTextSize(15);
        position.setGravity(Gravity.CENTER);
        top.addView(position, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        saveButton = Ui.textButton(this, getString(R.string.save));
        saveButton.setTextColor(Ui.ACCENT);
        saveButton.setOnClickListener(v -> saveEdited());
        top.addView(saveButton);
        column.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));

        FrameLayout stage = new FrameLayout(this);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription(getString(R.string.edit));
        GestureDetector swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                edit();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (Math.abs(vx) < Math.abs(vy) || Math.abs(vx) < 600) return false;
                show(vx < 0 ? index + 1 : index - 1);
                return true;
            }
        });
        preview.setOnTouchListener((v, ev) -> swipe.onTouchEvent(ev));
        stage.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        stage.addView(progress, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        column.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        TextView edit = Ui.textButton(this, getString(R.string.edit));
        edit.setOnClickListener(v -> edit());
        actions.addView(edit);
        TextView remove = Ui.textButton(this, getString(R.string.remove));
        remove.setOnClickListener(v -> removeCurrent());
        actions.addView(remove);
        column.addView(actions);

        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        strip = new LinearLayout(this);
        strip.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        stripScroll.addView(strip);
        column.addView(stripScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        shareButton = Ui.textButton(this, getString(R.string.share));
        shareButton.setTextColor(Color.BLACK);
        shareButton.setTextSize(16);
        shareButton.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(this, 22)));
        shareButton.setOnClickListener(v -> share());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        int m = Ui.dp(this, 12);
        lp.setMargins(m, m / 2, m, m);
        column.addView(shareButton, lp);

        Ui.padForSystemBars(column);
        return column;
    }

    private void rebuildStrip() {
        strip.removeAllViews();
        int size = Ui.dp(this, 60);
        int gap = Ui.dp(this, 4);
        for (int i = 0; i < current.size(); i++) {
            final int at = i;
            FrameLayout cell = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cell.addView(iv, new FrameLayout.LayoutParams(size, size));
            if (isEdited(i)) {
                TextView mark = new TextView(this);
                mark.setText(R.string.edited);
                mark.setTextSize(9);
                mark.setTextColor(Color.BLACK);
                mark.setBackgroundColor(Ui.ACCENT);
                mark.setPadding(gap, 0, gap, 0);
                cell.addView(mark, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.START));
            }
            cell.setPadding(gap / 2, gap / 2, gap / 2, gap / 2);
            cell.setOnClickListener(v -> show(at));
            cell.setContentDescription(getString(R.string.photo_position, i + 1, current.size()));
            thumbs.load(current.get(i), -1, iv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size + gap, size + gap);
            lp.rightMargin = gap;
            strip.addView(cell, lp);
        }
        highlightStrip();
        updateButtons();
    }

    private void highlightStrip() {
        for (int i = 0; i < strip.getChildCount(); i++) {
            strip.getChildAt(i).setBackgroundColor(i == index ? Ui.ACCENT : Color.TRANSPARENT);
        }
        View chosen = strip.getChildAt(index);
        if (chosen != null) {
            stripScroll.post(() -> stripScroll.smoothScrollTo(
                    Math.max(0, chosen.getLeft() - stripScroll.getWidth() / 2 + chosen.getWidth() / 2), 0));
        }
    }

    private void updateButtons() {
        int n = current.size();
        position.setText(n > 1 ? getString(R.string.photo_position, index + 1, n) : "");
        shareButton.setText(n > 1 ? getString(R.string.share_count, n) : getString(R.string.share));
        int unsaved = unsavedEdits().size();
        saveButton.setVisibility(unsaved > 0 ? View.VISIBLE : View.INVISIBLE);
        saveButton.setText(unsaved > 1 ? getString(R.string.save_count, unsaved) : getString(R.string.save));
    }

    private boolean isEdited(int i) {
        return !current.get(i).equals(originals.get(i));
    }

    private List<Uri> unsavedEdits() {
        List<Uri> out = new ArrayList<>();
        for (int i = 0; i < current.size(); i++) {
            if (isEdited(i) && !saved.contains(current.get(i))) out.add(current.get(i));
        }
        return out;
    }

    // ------------------------------------------------------------ preview

    private void show(int i) {
        if (i < 0 || i >= current.size()) return;
        index = i;
        highlightStrip();
        updateButtons();
        final int token = ++previewToken;
        final Uri uri = current.get(i);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        final int maxSide = Math.max(dm.widthPixels, dm.heightPixels);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            Bitmap b;
            try {
                b = ImageUtils.decodeBitmapWithOrientation(getContentResolver(), uri, maxSide);
            } catch (OutOfMemoryError e) {
                b = null;
            }
            final Bitmap result = b;
            main.post(() -> {
                if (token != previewToken || isFinishing()) return;
                progress.setVisibility(View.GONE);
                preview.setImageBitmap(result);
                if (result == null) {
                    Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
                }
            });
        }, "ImgEdtPreview").start();
    }

    private void removeCurrent() {
        if (busy) return;
        if (current.size() == 1) {
            finish();
            return;
        }
        originals.remove(index);
        current.remove(index);
        if (index >= current.size()) index = current.size() - 1;
        rebuildStrip();
        show(index);
    }

    // ------------------------------------------------------------ editing

    private Intent editorIntent(Uri uri, boolean returnResult) {
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, uri);
        editor.putExtra(EditorActivity.EXTRA_RETURN_RESULT, returnResult);
        editor.setData(uri);
        editor.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return editor;
    }

    private void edit() {
        if (busy) return;
        startActivityForResult(editorIntent(current.get(index), true), REQUEST_EDIT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SINGLE) {
            finish();
            return;
        }
        if (requestCode == REQUEST_EDIT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            current.set(index, data.getData());
            rebuildStrip();
            show(index);
        }
    }

    // ------------------------------------------------------- share and save

    private void share() {
        if (busy) return;
        Intent send = ShareIntents.build(getContentResolver(), current);
        if (send == null) return;
        try {
            startActivity(Intent.createChooser(send, getResources().getQuantityString(
                    R.plurals.share_title, current.size(), current.size())));
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_SHORT).show();
        }
    }

    private void saveEdited() {
        if (busy) return;
        if (ImageUtils.needsLegacyWritePermission()
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_WRITE);
            return;
        }
        final List<Uri> todo = unsavedEdits();
        if (todo.isEmpty()) return;
        setBusy(true);
        new Thread(() -> {
            final List<Uri> done = new ArrayList<>();
            for (Uri u : todo) {
                try {
                    ImageUtils.copyToGallery(this, u);
                    done.add(u);
                } catch (Exception e) {
                    // Counted below
                }
            }
            main.post(() -> {
                setBusy(false);
                saved.addAll(done);
                updateButtons();
                if (isFinishing()) return;
                if (done.size() < todo.size()) {
                    Toast.makeText(this, R.string.save_failed, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, getString(R.string.saved_count, done.size()), Toast.LENGTH_SHORT).show();
                }
            });
        }, "ImgEdtSaveAll").start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode != REQUEST_WRITE) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) saveEdited();
        else Toast.makeText(this, R.string.save_needs_permission, Toast.LENGTH_SHORT).show();
    }

    private void setBusy(boolean b) {
        busy = b;
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onBackPressed() {
        if (busy) return;
        if (unsavedEdits().isEmpty()) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage(R.string.discard_message)
                .setPositiveButton(R.string.discard, (d, w) -> finish())
                .setNegativeButton(R.string.keep, null)
                .show();
    }
}
