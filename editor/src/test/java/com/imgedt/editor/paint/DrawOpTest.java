package com.imgedt.editor.paint;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void copiesAreIndependent() {
        DrawOp.Stroke line = new DrawOp.Stroke(DrawOp.Stroke.NEON, 0xFF112233, 6f);
        line.add(1, 2);
        line.add(3, 4);
        DrawOp.Text text = new DrawOp.Text();
        text.text = "Hi";
        text.style = DrawOp.Text.STYLE_FRAME;
        text.font = DrawOp.Text.FONT_MONO;
        text.align = 1;
        text.cx = 50;
        text.cy = 60;
        text.size = 30;
        text.rotation = 15;
        text.mirrored = true;
        text.color = 0xFFFF0000;
        DrawOp.Sticker sticker = new DrawOp.Sticker();
        sticker.emoji = "\uD83D\uDE00";
        sticker.size = 80;
        DrawOp.Shape box = new DrawOp.Shape(DrawOp.Shape.RECTANGLE, 0xFF00FF00, 2f, false, 5, 5);
        box.x1 = 40;
        box.y1 = 30;

        List<DrawOp> copies = DrawOp.copyAll(Arrays.<DrawOp>asList(line, text, sticker, box));
        assertEquals(4, copies.size());

        DrawOp.Stroke lineCopy = (DrawOp.Stroke) copies.get(0);
        lineCopy.add(9, 9);
        assertEquals(2, line.pointCount());
        assertEquals(3, lineCopy.pointCount());
        assertEquals(DrawOp.Stroke.NEON, lineCopy.brush);
        assertEquals(6f, lineCopy.width, 0f);

        DrawOp.Text textCopy = (DrawOp.Text) copies.get(1);
        assertNotSame(text, textCopy);
        assertEquals("Hi", textCopy.text);
        assertEquals(DrawOp.Text.STYLE_FRAME, textCopy.style);
        assertEquals(DrawOp.Text.FONT_MONO, textCopy.font);
        assertEquals(1, textCopy.align);
        assertEquals(15f, textCopy.rotation, 0f);
        assertTrue(textCopy.mirrored);
        assertEquals(0xFFFF0000, textCopy.color);
        textCopy.cx = 0;
        assertEquals(50f, text.cx, 0f);

        assertEquals("\uD83D\uDE00", ((DrawOp.Sticker) copies.get(2)).emoji);
        assertEquals(80f, ((DrawOp.Sticker) copies.get(2)).size, 0f);

        DrawOp.Shape boxCopy = (DrawOp.Shape) copies.get(3);
        assertEquals(40f, boxCopy.x1, 0f);
        assertEquals(5f, boxCopy.y0, 0f);
        assertEquals(DrawOp.Shape.RECTANGLE, boxCopy.type);
    }

    @Test
    public void copyAllOfNothingIsEmpty() {
        assertTrue(DrawOp.copyAll(null).isEmpty());
    }
}
