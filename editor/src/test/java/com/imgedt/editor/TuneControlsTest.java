package com.imgedt.editor;

import android.content.Context;
import android.view.ViewGroup;

import com.imgedt.editor.crop.CropRotationWheel;
import com.imgedt.editor.filter.FilterParams;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The Telegram-style tint rows and straightening wheel behave as Telegram's do. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TuneControlsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    private static RadioDot dot(TintToolRow row, int index) {
        ViewGroup dots = (ViewGroup) row.getChildAt(1);
        return (RadioDot) dots.getChildAt(index);
    }

    @Test
    public void tintRowHasOneDotPerColorAndMarksTheCurrentOne() {
        int[] colors = FilterParams.SHADOW_TINTS;
        TintToolRow row = new TintToolRow(context, "Tint shadows", colors, colors[3], c -> { });
        assertEquals(colors.length, ((ViewGroup) row.getChildAt(1)).getChildCount());
        for (int i = 0; i < colors.length; i++) assertEquals(i == 3, dot(row, i).isChecked());
    }

    @Test
    public void tappingADotPicksItsColorOnce() {
        int[] colors = FilterParams.HIGHLIGHT_TINTS;
        int[] picked = {-1, 0};
        TintToolRow row = new TintToolRow(context, "Tint highlights", colors, 0, c -> {
            picked[0] = c;
            picked[1]++;
        });
        dot(row, 2).performClick();
        assertEquals(colors[2], picked[0]);
        assertEquals(colors[2], row.getColor());
        assertTrue(dot(row, 2).isChecked());
        assertFalse(dot(row, 0).isChecked());
        dot(row, 2).performClick();
        assertEquals("tapping the chosen color again changes nothing", 1, picked[1]);
    }

    @Test
    public void wheelTurnsOnlyFortyFiveDegreesEachWay() {
        CropRotationWheel wheel = new CropRotationWheel(context);
        wheel.setAngle(60);
        assertEquals(45f, wheel.getAngle(), 0f);
        wheel.setAngle(-100);
        assertEquals(-45f, wheel.getAngle(), 0f);
        wheel.setAngle(12.5f);
        assertEquals(12.5f, wheel.getAngle(), 0f);
    }
}
