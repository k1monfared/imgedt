package com.imgedt.editor.history;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WithoutCaptionsTest {

    private static EditStep step(float exposure, String caption) {
        return new EditStep(new float[]{exposure}, new int[0], null, null, new byte[0], caption);
    }

    @Test
    public void captionsGoAndStepsThatOnlyChangedOneMergeAway() {
        EditHistory h = new EditHistory(step(0, ""));
        h.push(step(0, "one"));
        h.push(step(5, "one"));
        h.push(step(5, "two"));
        h.push(step(9, "two"));
        h.undo(); // on (5, two)

        EditHistory clean = h.withoutCaptions();

        assertEquals(3, clean.size());
        assertEquals("", clean.current().caption);
        assertEquals(5f, clean.current().floats[0], 0f);
        assertEquals(9f, clean.redo().floats[0], 0f);
    }
}
