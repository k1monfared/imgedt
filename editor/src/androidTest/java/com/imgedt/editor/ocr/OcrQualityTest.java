package com.imgedt.editor.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Random;

import static org.junit.Assert.assertTrue;

/**
 * How well the reader does on hard pictures, before and after the change: the small
 * model on the raw photo (as first shipped) against the best model on the cleaned
 * photo (as now). Writes a table to Download/imgedt-screens/ocr-quality.txt, which CI
 * prints, and fails if the new way reads worse.
 */
@RunWith(AndroidJUnit4.class)
public class OcrQualityTest {

    private static final class Sample {
        final String name;
        final Bitmap picture;
        final String expected;

        Sample(String name, Bitmap picture, String... lines) {
            this.name = name;
            this.picture = picture;
            this.expected = String.join(" ", lines);
        }
    }

    private static Paint text(Typeface face, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    /** Gray noise, and a blur from shrinking and enlarging, as a phone photo has. */
    private static Bitmap photographed(Bitmap b, int noise, float shrink, long seed) {
        Random r = new Random(seed);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int n = r.nextInt(2 * noise + 1) - noise;
            int c = px[i];
            int red = clamp(((c >> 16) & 0xFF) + n), g = clamp(((c >> 8) & 0xFF) + n), bl = clamp((c & 0xFF) + n);
            px[i] = 0xFF000000 | (red << 16) | (g << 8) | bl;
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        Bitmap small = Bitmap.createScaledBitmap(b, Math.round(w * shrink), Math.round(h * shrink), true);
        return Bitmap.createScaledBitmap(small, w, h, true);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static Sample[] samples() {
        Sample[] out = new Sample[4];

        Bitmap receipt = Bitmap.createBitmap(1000, 700, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(receipt);
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(0, 0, 1000, 700, 0xFFEDEAE4, 0xFF4A4843, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1000, 700, shade);
        Paint mono = text(Typeface.MONOSPACE, 44, 0xFF1A1A1A);
        String[] r = {"ORDER 0045-0081", "TOTAL 20.50", "TEL 604 555 0199", "THANK YOU"};
        for (int i = 0; i < r.length; i++) c.drawText(r[i], 80, 150 + i * 140, mono);
        out[0] = new Sample("receipt in shadow", photographed(receipt, 22, 0.55f, 1), r);

        Bitmap screen = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888);
        c = new Canvas(screen);
        c.drawColor(0xFF121212);
        Paint light = text(Typeface.SANS_SERIF, 42, 0xFFB8B8B8);
        String[] s = {"Meeting at 10:30 in room B204", "Bring the Q3 report"};
        for (int i = 0; i < s.length; i++) c.drawText(s[i], 60, 180 + i * 120, light);
        out[1] = new Sample("dark screen", photographed(screen, 10, 0.7f, 2), s);

        Bitmap faint = Bitmap.createBitmap(1100, 500, Bitmap.Config.ARGB_8888);
        c = new Canvas(faint);
        c.drawColor(0xFFC8C8C0);
        Paint serif = text(Typeface.SERIF, 46, 0xFF8C8C86);
        String[] f = {"Invoice 2027-0103", "Please pay within 30 days"};
        for (int i = 0; i < f.length; i++) c.drawText(f[i], 70, 190 + i * 130, serif);
        out[2] = new Sample("faint print", photographed(faint, 14, 0.6f, 3), f);

        Bitmap small = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888);
        c = new Canvas(small);
        c.drawColor(0xFFF5F5F5);
        Paint tiny = text(Typeface.SANS_SERIF, 19, 0xFF303030);
        String[] t = {"The quick brown fox jumps over 13 lazy dogs", "Room 0.15 opens at 9:05"};
        for (int i = 0; i < t.length; i++) c.drawText(t[i], 30, 110 + i * 60, tiny);
        out[3] = new Sample("small print", photographed(small, 12, 0.8f, 4), t);
        return out;
    }

    /** Character error rate: edits needed over the expected length, on upper case with single spaces. */
    static float errorRate(String expected, String got) {
        String a = flat(expected), b = flat(got);
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return (float) prev[b.length()] / Math.max(1, a.length());
    }

    private static String flat(String s) {
        return s.toUpperCase(Locale.US).replaceAll("\\s+", " ").trim();
    }

    private static File fastModel(Context ctx) throws Exception {
        File root = new File(ctx.getFilesDir(), "ocr-fast");
        File model = new File(new File(root, "tessdata"), "eng.traineddata");
        if (!model.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            model.getParentFile().mkdirs();
            Context test = InstrumentationRegistry.getInstrumentation().getContext();
            try (InputStream in = test.getAssets().open("tessdata-fast/eng.traineddata");
                 OutputStream out = new FileOutputStream(model)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        return root;
    }

    @Test
    public void theBestModelOnACleanedPhotoReadsBetter() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        OcrEngine.Options[] ways = {
                new OcrEngine.Options(fastModel(ctx), false),
                new OcrEngine.Options(fastModel(ctx), true),
                new OcrEngine.Options(OcrEngine.prepareData(ctx), false),
                new OcrEngine.Options(OcrEngine.prepareData(ctx), true),
        };
        String[] names = {"small model, raw", "small model, cleaned", "best model, raw", "best model, cleaned"};
        float[] total = new float[ways.length];
        long[] time = new long[ways.length];
        StringBuilder report = new StringBuilder("Character error rate (lower is better), and what was read\n\n");
        for (Sample s : samples()) {
            report.append("## ").append(s.name).append("\nexpected: ").append(s.expected).append('\n');
            for (int i = 0; i < ways.length; i++) {
                long t0 = SystemClock.elapsedRealtime();
                String got = OcrEngine.read(s.picture, null, ways[i]).text;
                time[i] += SystemClock.elapsedRealtime() - t0;
                float e = errorRate(s.expected, got);
                total[i] += e;
                report.append(String.format(Locale.US, "%-22s %5.1f%%  %s%n", names[i], 100 * e,
                        got.replace('\n', ' ')));
            }
            report.append('\n');
        }
        report.append("## average over ").append(samples().length).append(" pictures\n");
        for (int i = 0; i < ways.length; i++) {
            report.append(String.format(Locale.US, "%-22s %5.1f%%  %d ms in all%n", names[i],
                    100 * total[i] / samples().length, time[i]));
        }
        save(ctx, report.toString());
        assertTrue(report.toString(), total[3] < total[0]);
    }

    private static void save(Context ctx, String text) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 29) return;
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "ocr-quality.txt");
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/imgedt-screens");
            android.net.Uri uri = ctx.getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return;
            try (OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                out.write(text.getBytes("UTF-8"));
            }
        } catch (Exception ignored) {
            // The table is only for reading.
        }
    }
}
