package com.imgedt.editor.history;

import com.imgedt.editor.filter.FilterParams;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SharedEditsTest {

    private static EditStep step(float exposure, float contrast) {
        FilterParams p = new FilterParams();
        p.exposureValue = exposure;
        p.contrastValue = contrast;
        return new EditStep(p.floatState(), p.intState(), null, null, new byte[0], "");
    }

    @Test
    public void onlyWhatWasChangedGoesToTheOtherPhotos() {
        SharedEdits shared = new SharedEdits();
        shared.take(step(0, 25), step(40, 25));
        assertEquals(step(40, -10), shared.applyTo(step(5, -10)));
    }

    @Test
    public void lookingAtAnotherPhotoKeepsTheChanges() {
        SharedEdits shared = new SharedEdits();
        shared.take(step(0, 0), step(40, 0));
        // A photo that already has that value is shown with it, and nothing is touched.
        shared.take(step(40, 0), shared.applyTo(step(40, 0)));
        assertEquals(step(40, 7), shared.applyTo(step(0, 7)));
    }

    @Test
    public void aLaterChangeReplacesTheEarlierOne() {
        SharedEdits shared = new SharedEdits();
        shared.take(step(0, 0), step(40, 0));
        shared.take(step(3, 0), step(-20, 0));
        assertEquals(step(-20, 0), shared.applyTo(step(9, 0)));
    }

    @Test
    public void puttingAPhotoBackAsItWasDropsTheChange() {
        SharedEdits shared = new SharedEdits();
        shared.take(step(0, 0), step(40, 0));
        shared.take(step(0, 0), step(0, 0));
        assertTrue(shared.isEmpty());
    }
}
