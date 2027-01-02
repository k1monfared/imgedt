package com.imgedt.editor.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Reading text with the engine that ships in the app, on pictures made here. */
@RunWith(AndroidJUnit4.class)
public class OcrEngineTest {

    private static Context context() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    private static Paint text(Typeface face, float size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTypeface(face);
        p.setTextSize(size);
        return p;
    }

    private static String flat(String s) {
        return s.toUpperCase(Locale.US).replaceAll("\\s+", " ");
    }

    @Test
    public void theEngineRunsHere() {
        assertTrue(OcrEngine.available());
    }

    @Test
    public void theWholePhotoGivesEveryPartInEveryFont() throws Exception {
        Bitmap b = Bitmap.createBitmap(1400, 1000, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        c.drawText("QUARTERLY REPORT", 80, 140, text(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), 84));
        c.drawText("Sales grew in every region", 80, 420, text(Typeface.SERIF, 48));
        c.drawText("Call 555 0199 today", 760, 820, text(Typeface.MONOSPACE, 40));

        OcrEngine.Result r = OcrEngine.read(context(), b, null);

        String all = flat(r.text);
        assertTrue(all, all.contains("QUARTERLY REPORT"));
        assertTrue(all, all.contains("SALES GREW IN EVERY REGION"));
        assertTrue(all, all.contains("555 0199"));
        assertTrue("separate parts: " + r.blocks.size(), r.blocks.size() >= 2);
    }

    @Test
    public void aTurnedBoxReadsASlantedLineAndOnlyThatLine() throws Exception {
        Bitmap b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        Paint p = text(Typeface.SANS_SERIF, 56);
        c.drawText("Leave me out", 60, 120, p);
        c.save();
        c.rotate(-20, 600, 520);
        float w = p.measureText("Fresh bread daily");
        c.drawText("Fresh bread daily", 600 - w / 2f, 540, p);
        c.restore();

        TextBox box = new TextBox(600, 520, w + 60, 110, -20);
        OcrEngine.Result r = OcrEngine.read(context(), b, box);

        String got = flat(r.text);
        assertTrue(got, got.contains("FRESH BREAD DAILY"));
        assertFalse(got, got.contains("LEAVE"));
        assertFalse(r.blocks.isEmpty());
        // What was found is drawn back on the photo, inside the box.
        float[] q = r.blocks.get(0).quad;
        for (int i = 0; i < 4; i++) {
            float[] l = box.toLocal(q[2 * i], q[2 * i + 1]);
            assertTrue(Math.abs(l[0]) <= box.width / 2f + 2 && Math.abs(l[1]) <= box.height / 2f + 2);
        }
    }

    @Test
    public void aBlankPhotoHasNoText() throws Exception {
        Bitmap b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        assertEquals("", OcrEngine.read(context(), b, null).text);
    }

    @Test
    public void theUprightCopyPutsTheBoxStraight() {
        Bitmap b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        // A black square at the box's top left corner, turned with the box.
        TextBox box = new TextBox(100, 100, 80, 40, 30);
        Canvas c = new Canvas(b);
        c.rotate(30, 100, 100);
        Paint black = new Paint();
        black.setColor(Color.BLACK);
        c.drawRect(60, 80, 70, 90, black);

        Bitmap copy = OcrEngine.uprightCopy(b, box, 2f);
        assertEquals(160, copy.getWidth());
        assertEquals(80, copy.getHeight());
        assertTrue(Color.red(copy.getPixel(10, 10)) < 60);
        assertTrue(Color.red(copy.getPixel(150, 70)) > 200);
    }
}
