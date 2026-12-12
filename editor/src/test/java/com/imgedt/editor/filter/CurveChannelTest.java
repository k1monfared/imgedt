package com.imgedt.editor.filter;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CurveChannelTest {

    private static final float DELTA = 0.0001f;

    @Test
    public void newCurveIsIdentity() {
        CurveChannel c = new CurveChannel();
        assertTrue(c.isDefault());
        for (int i = 0; i <= 20; i++) {
            float x = i / 20f;
            assertEquals(x, c.evaluate(x), DELTA);
        }
    }

    @Test
    public void passesThroughControlPoints() {
        CurveChannel c = new CurveChannel();
        c.set(1, 0.4f);
        c.set(3, 0.6f);
        assertFalse(c.isDefault());
        for (int i = 0; i < CurveChannel.POINT_COUNT; i++) {
            assertEquals(c.outputs[i], c.evaluate(CurveChannel.INPUTS[i]), DELTA);
        }
    }

    @Test
    public void staysMonotoneAndInRange() {
        CurveChannel c = new CurveChannel();
        c.set(0, 0.1f);
        c.set(1, 0.15f);
        c.set(2, 0.8f);
        c.set(3, 0.82f);
        c.set(4, 1f);
        float prev = -1;
        for (int i = 0; i <= 400; i++) {
            float y = c.evaluate(i / 400f);
            assertTrue(y >= 0f && y <= 1f);
            assertTrue("curve went down at " + i, y >= prev - 1e-5f);
            prev = y;
        }
    }

    @Test
    public void setClampsValues() {
        CurveChannel c = new CurveChannel();
        c.set(2, 1.7f);
        assertEquals(1f, c.outputs[2], DELTA);
        c.set(2, -3f);
        assertEquals(0f, c.outputs[2], DELTA);
    }

    @Test
    public void evaluateClampsInput() {
        CurveChannel c = new CurveChannel();
        assertEquals(0f, c.evaluate(-1f), DELTA);
        assertEquals(1f, c.evaluate(2f), DELTA);
    }

    @Test
    public void copyAndReset() {
        CurveChannel a = new CurveChannel();
        a.set(2, 0.7f);
        CurveChannel b = new CurveChannel();
        b.copyFrom(a);
        assertEquals(0.7f, b.outputs[2], DELTA);
        b.reset();
        assertTrue(b.isDefault());
        assertFalse(a.isDefault());
    }
}
