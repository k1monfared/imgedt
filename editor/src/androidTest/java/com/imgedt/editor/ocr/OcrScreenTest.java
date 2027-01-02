package com.imgedt.editor.ocr;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.imgedt.editor.EditSession;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The text screen as a person uses it: a turned box, then the whole photo. It also
 * saves what the screen looks like at each step (CI puts the pictures in the log and
 * in the device test files).
 */
@RunWith(AndroidJUnit4.class)
public class OcrScreenTest {

    private static final float TURN = -14;

    @After
    public void tearDown() {
        EditSession.end();
    }

    /** A poster: a title, a paragraph in another font and a slanted sticker. */
    static Bitmap poster() {
        Bitmap b = Bitmap.createBitmap(1500, 2000, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, 0, 2000, 0xFFF4EBDD, 0xFFE2D3BC, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1500, 2000, bg);
        Paint title = text(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), 120, 0xFF2B2B2B);
        c.drawText("FARMERS MARKET", 110, 260, title);
        Paint body = text(Typeface.SERIF, 60, 0xFF3A3A3A);
        c.drawText("Every Saturday morning", 110, 520, body);
        c.drawText("from eight until noon", 110, 600, body);
        c.save();
        c.rotate(TURN, 750, 1300);
        Paint band = new Paint();
        band.setColor(0xFFFFD54F);
        c.drawRect(250, 1200, 1250, 1400, band);
        Paint sticker = text(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), 84, 0xFF1B1B1B);
        float w = sticker.measureText("Fresh bread daily");
        c.drawText("Fresh bread daily", 750 - w / 2f, 1330, sticker);
        c.restore();
        c.drawText("Call 604 555 0199", 110, 1800, text(Typeface.MONOSPACE, 56, 0xFF2B2B2B));
        return b;
    }

    private static Paint text(Typeface face, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    @Test
    public void aTurnedBoxThenTheWholePhoto() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap photo = poster();
        EditSession.start(photo.copy(Bitmap.Config.ARGB_8888, false)).preview = photo;

        try (ActivityScenario<OcrActivity> scenario = ActivityScenario.launch(OcrActivity.class)) {
            SystemClock.sleep(800);
            shot("1-open");

            scenario.onActivity(a -> find(a, OcrView.class).setBox(new TextBox(750, 1300, 1060, 230, TURN)));
            SystemClock.sleep(500);
            shot("2-box");

            scenario.onActivity(a -> byDescription(a, "Read the text in the box").performClick());
            String boxText = waitForText(scenario);
            SystemClock.sleep(800);
            shot("3-box-read");
            String got = boxText.toUpperCase(Locale.US);
            assertTrue(boxText, got.contains("FRESH BREAD DAILY"));
            assertTrue(boxText, !got.contains("FARMERS"));
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            AtomicReference<CharSequence> clip = new AtomicReference<>();
            scenario.onActivity(a -> clip.set(cm.getPrimaryClip().getItemAt(0).getText()));
            assertTrue(String.valueOf(clip.get()), String.valueOf(clip.get()).toUpperCase(Locale.US).contains("FRESH BREAD"));

            scenario.onActivity(a -> {
                byDescription(a, "Remove this box").performClick();
                byDescription(a, "Read the whole photo").performClick();
            });
            String all = waitForText(scenario).toUpperCase(Locale.US).replaceAll("\\s+", " ");
            SystemClock.sleep(2500); // past the "copied" note
            shot("4-whole-photo");
            assertTrue(all, all.contains("FARMERS MARKET"));
            assertTrue(all, all.contains("EVERY SATURDAY MORNING"));
            assertTrue(all, all.contains("604 555 0199"));
        }
    }

    @Test
    public void twoBoxesGiveTwoPartsThatAreKeptWithThePhoto() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.net.Uri uri = android.net.Uri.parse("content://media/external/images/media/987654321");
        OcrStore.forget(ctx, uri);
        Bitmap photo = poster();
        EditSession.start(photo.copy(Bitmap.Config.ARGB_8888, false)).preview = photo;
        android.content.Intent intent = new android.content.Intent(ctx, OcrActivity.class)
                .putExtra(OcrActivity.EXTRA_PHOTO, uri);

        try (ActivityScenario<OcrActivity> scenario = ActivityScenario.launch(intent)) {
            SystemClock.sleep(800);
            scenario.onActivity(a -> {
                OcrView v = find(a, OcrView.class);
                v.setBox(TextBox.spanning(90, 150, 1420, 290));       // the title
                v.startAnother();
                v.setBox(new TextBox(750, 1300, 1060, 230, TURN));   // the slanted sticker
            });
            SystemClock.sleep(500);
            shot("5-two-boxes");
            scenario.onActivity(a -> byDescription(a, "Read the text in the 2 boxes").performClick());
            waitForText(scenario);
            SystemClock.sleep(2500);
            shot("6-two-parts");

            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            AtomicReference<String> clip = new AtomicReference<>();
            scenario.onActivity(a -> clip.set(String.valueOf(cm.getPrimaryClip().getItemAt(0).getText())));
            String[] lines = clip.get().toUpperCase(Locale.US).split("\n");
            assertTrue(clip.get(), lines.length == 2);
            assertTrue(clip.get(), lines[0].contains("FARMERS MARKET"));
            assertTrue(clip.get(), lines[1].contains("FRESH BREAD DAILY"));

            java.util.List<OcrStore.Reading> kept = OcrStore.load(ctx, uri);
            assertTrue("kept " + kept.size(), kept.size() == 2);
            assertNotNull(kept.get(1).box);

            scenario.onActivity(a -> byDescription(a, "Texts kept with this photo").performClick());
            SystemClock.sleep(800);
            shot("7-kept-texts");
        }

        // A new visit finds them, and deleting one keeps the other.
        try (ActivityScenario<OcrActivity> scenario = ActivityScenario.launch(
                intent.putExtra(OcrActivity.EXTRA_SHOW_TEXTS, true))) {
            SystemClock.sleep(800);
            scenario.onActivity(a -> byDescription(a, "Delete this text").performClick());
            SystemClock.sleep(300);
            assertTrue(OcrStore.load(ctx, uri).size() == 1);
        } finally {
            OcrStore.forget(ctx, uri);
        }
    }

    /** Waits for a reading to end and returns the text shown. */
    private static String waitForText(ActivityScenario<OcrActivity> scenario) {
        AtomicReference<String> text = new AtomicReference<>();
        long end = SystemClock.uptimeMillis() + 60_000;
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(300);
            scenario.onActivity(a -> {
                View busy = byClass(a, android.widget.ProgressBar.class);
                if (busy.getVisibility() == View.VISIBLE) return;
                android.widget.TextView t = resultText(a.getWindow().getDecorView());
                text.set(t == null ? "" : t.getText().toString());
            });
            if (text.get() != null) return text.get();
        }
        throw new AssertionError("Reading took over a minute");
    }

    private static android.widget.TextView resultText(View v) {
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).isTextSelectable()) {
            return (android.widget.TextView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.widget.TextView t = resultText(g.getChildAt(i));
                if (t != null) return t;
            }
        }
        return null;
    }

    private static <T extends View> T find(Activity a, Class<T> type) {
        T v = byClassIn(a.getWindow().getDecorView(), type);
        assertNotNull(type.getSimpleName(), v);
        return v;
    }

    private static View byClass(Activity a, Class<? extends View> type) {
        return find(a, type);
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T byClassIn(View v, Class<T> type) {
        if (type.isInstance(v)) return (T) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                T t = byClassIn(g.getChildAt(i), type);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static View byDescription(Activity a, String description) {
        java.util.ArrayList<View> out = new java.util.ArrayList<>();
        a.getWindow().getDecorView().findViewsWithText(out, description, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(description, !out.isEmpty());
        return out.get(0);
    }

    /** Saves the screen to Download/imgedt-screens, for the CI log. A missing picture fails nothing. */
    private static void shot(String name) {
        try {
            Bitmap screen = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            if (screen == null || android.os.Build.VERSION.SDK_INT < 29) return;
            Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "ocr-" + name + ".png");
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png");
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/imgedt-screens");
            android.net.Uri uri = ctx.getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return;
            try (java.io.OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                screen.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Exception ignored) {
            // Pictures are only for looking at.
        }
    }
}
