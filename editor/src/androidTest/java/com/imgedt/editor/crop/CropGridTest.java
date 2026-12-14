package com.imgedt.editor.crop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CropGridTest {

    /** How strongly a line down the frame shows at ninth {@code i}. */
    private static int lineAt(boolean thirds, boolean ninths, int i) {
        CropAreaView view = new CropAreaView(InstrumentationRegistry.getInstrumentation().getTargetContext());
        view.layout(0, 0, 900, 900);
        view.setCropRect(new RectF(0, 0, 900, 900));
        view.showGuides(thirds, ninths);
        Bitmap drawn = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(drawn));
        int strongest = 0;
        // Halfway between two crossing lines, a pixel either side of where the line falls.
        for (int x = i * 100 - 2; x <= i * 100 + 2; x++) {
            strongest = Math.max(strongest, Color.alpha(drawn.getPixel(x, 450)));
        }
        return strongest;
    }

    @Test
    public void noGridAtRest() {
        assertEquals(0, lineAt(false, false, 3));
    }

    @Test
    public void thirdsWithoutNinthsWhileMoving() {
        assertTrue(lineAt(true, false, 3) > 0);
        assertEquals(0, lineAt(true, false, 1));
    }

    @Test
    public void fainterNinthsWhileRotating() {
        assertTrue(lineAt(true, true, 1) > 0);
        assertTrue(lineAt(true, true, 3) > lineAt(true, true, 1));
    }
}
