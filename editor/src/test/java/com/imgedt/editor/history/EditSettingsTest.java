package com.imgedt.editor.history;

import com.imgedt.editor.filter.FilterParams;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EditSettingsTest {

    private static EditStep step(FilterParams p, String base, String caption) {
        return new EditStep(p.floatState(), p.intState(), base, null, new byte[0], caption);
    }

    private static FilterParams read(EditStep s) {
        FilterParams p = new FilterParams();
        p.restoreState(s.floats, s.ints);
        return p;
    }

    @Test
    public void onlyChangedSettingsAreListedWithTheirValues() {
        FilterParams p = new FilterParams();
        p.exposureValue = 30;
        p.contrastValue = -10;
        p.fadeValue = 5;
        p.shadowsTintColor = FilterParams.SHADOW_TINTS[1];
        p.curveRed.outputs[0] = 10;
        List<EditSettings.Setting> changed = EditSettings.changed(step(p, null, ""));
        StringBuilder rows = new StringBuilder();
        for (EditSettings.Setting s : changed) rows.append(s.label(p.floatState())).append('|');
        assertEquals("Exposure  +30|Contrast  -10|Fade  +5|Tint shadows|Curves|", rows.toString());
        assertTrue(EditSettings.changed(step(new FilterParams(), "crop", "hi")).isEmpty());
    }

    @Test
    public void pastingChangesOnlyTheCopiedSettings() {
        FilterParams from = new FilterParams();
        from.exposureValue = 30;
        from.contrastValue = 20;
        from.blurType = FilterParams.BLUR_RADIAL;
        from.blurSize = 0.4f;
        FilterParams to = new FilterParams();
        to.contrastValue = -50;
        to.warmthValue = 7;

        EditStep out = EditSettings.apply(step(to, "crop", "mine"), from.floatState(), from.intState(),
                Arrays.asList(EditSettings.byId("exposure"), EditSettings.byId("blur")));

        FilterParams got = read(out);
        assertEquals(30, got.exposureValue, 0);
        assertEquals(-50, got.contrastValue, 0);
        assertEquals(7, got.warmthValue, 0);
        assertEquals(FilterParams.BLUR_RADIAL, got.blurType);
        assertEquals(0.4f, got.blurSize, 0);
        assertEquals("crop", out.base);
        assertEquals("mine", out.caption);
    }

    @Test
    public void pastingNothingChangesNothing() {
        FilterParams to = new FilterParams();
        to.grainValue = 3;
        EditStep before = step(to, null, "c");
        EditStep after = EditSettings.apply(before, new FilterParams().floatState(),
                new FilterParams().intState(), Collections.<EditSettings.Setting>emptyList());
        assertArrayEquals(before.floats, after.floats, 0);
        assertEquals(before, after);
    }
}
