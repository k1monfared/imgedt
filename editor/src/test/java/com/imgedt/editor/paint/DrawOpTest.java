package com.imgedt.editor.paint;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DrawOpTest {

    @Test
    public void strokeGrowsPastInitialCapacity() {
        DrawOp.Stroke s = new DrawOp.Stroke(DrawOp.Stroke.PEN, 0xFFFFFFFF, 4f);
        for (int i = 0; i < 1000; i++) s.add(i, i * 2);
        assertEquals(1000, s.pointCount());
        assertEquals(500f, s.x(500), 0f);
        assertEquals(1000f, s.y(500), 0f);
        assertEquals(999f, s.lastX(), 0f);
        assertEquals(1998f, s.lastY(), 0f);
    }

    @Test
    public void shapeStartsAsAPoint() {
        DrawOp.Shape s = new DrawOp.Shape(DrawOp.Shape.STAR, 0xFF00FF00, 3f, true, 10, 20);
        assertEquals(s.x0, s.x1, 0f);
        assertEquals(s.y0, s.y1, 0f);
    }
}
