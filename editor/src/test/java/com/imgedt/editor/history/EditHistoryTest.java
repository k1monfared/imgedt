package com.imgedt.editor.history;

import com.imgedt.editor.paint.DrawOp;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EditHistoryTest {

    private static EditStep step(float exposure) {
        return new EditStep(new float[]{exposure}, new int[]{0}, null, null, new byte[0], "");
    }

    @Test
    public void undoAndRedoWalkTheSteps() {
        EditHistory h = new EditHistory(step(0));
        assertFalse(h.canUndo());
        h.push(step(1));
        h.push(step(2));
        assertEquals(step(1), h.undo());
        assertEquals(step(0), h.undo());
        assertNull(h.undo());
        assertEquals(step(1), h.redo());
        assertEquals(step(2), h.redo());
        assertNull(h.redo());
    }

    @Test
    public void aNewChangeAfterUndoDropsTheStepsAhead() {
        EditHistory h = new EditHistory(step(0));
        h.push(step(1));
        h.undo();
        h.push(step(5));
        assertFalse(h.canRedo());
        assertEquals(step(0), h.undo());
    }

    @Test
    public void anUnchangedStateAddsNoStep() {
        EditHistory h = new EditHistory(step(0));
        assertFalse(h.push(step(0)));
        assertFalse(h.canUndo());
    }

    @Test
    public void originalUndoesEveryStepAndRedoWalksBack() {
        EditHistory h = new EditHistory(step(0));
        h.push(step(1));
        h.push(step(2));
        assertEquals(step(0), h.toFirst());
        assertFalse(h.canUndo());
        assertEquals(step(1), h.redo());
        assertEquals(step(2), h.redo());
    }

    @Test
    public void lastEditRedoesEveryStep() {
        EditHistory h = new EditHistory(step(0));
        h.push(step(1));
        h.push(step(2));
        h.toFirst();
        assertEquals(step(2), h.toLast());
        assertFalse(h.canRedo());
        assertEquals(step(1), h.undo());
    }

    @Test
    public void jumpingWhereYouAlreadyAreDoesNothing() {
        EditHistory h = new EditHistory(step(0));
        assertNull(h.toFirst());
        assertNull(h.toLast());
    }

    @Test
    public void survivesWritingAndReadingWithItsPlace() throws Exception {
        EditHistory h = new EditHistory(step(0));
        h.push(new EditStep(new float[]{1}, new int[]{2}, "base1.jpg", "draw1.png", new byte[]{7}, "Beach"));
        h.push(step(2));
        h.undo();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        h.write(new DataOutputStream(bytes));
        EditHistory back = EditHistory.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals("Beach", back.current().caption);
        assertEquals("base1.jpg", back.current().base);
        assertTrue(back.canUndo());
        assertTrue(back.canRedo());
        assertEquals(2, back.layers().size());
    }

    @Test
    public void drawingsRoundTripAsSeparateObjects() throws Exception {
        List<DrawOp> ops = new ArrayList<>();
        DrawOp.Stroke s = new DrawOp.Stroke(DrawOp.Stroke.NEON, 0xff00ff00, 7);
        s.add(1, 2);
        s.add(3, 4);
        ops.add(s);
        ops.add(new DrawOp.Shape(DrawOp.Shape.STAR, 5, 2, true, 8, 9));
        DrawOp.Text t = new DrawOp.Text();
        t.text = "hi";
        t.cx = 10;
        t.mirrored = true;
        ops.add(t);
        DrawOp.Sticker st = new DrawOp.Sticker();
        st.emoji = "😀";
        st.rotation = 45;
        ops.add(st);
        List<DrawOp> back = DrawOpCodec.decode(DrawOpCodec.encode(ops));
        assertEquals(4, back.size());
        assertEquals(4f, ((DrawOp.Stroke) back.get(0)).lastY(), 0);
        assertTrue(((DrawOp.Shape) back.get(1)).filled);
        assertEquals("hi", ((DrawOp.Text) back.get(2)).text);
        assertTrue(((DrawOp.Text) back.get(2)).mirrored);
        assertEquals(st.emoji, ((DrawOp.Sticker) back.get(3)).emoji);
        assertEquals(45f, ((DrawOp.Sticker) back.get(3)).rotation, 0);
    }

    @Test
    public void strokesAddedOnTheDrawScreenBecomeOneStepEach() {
        List<DrawOp> before = new ArrayList<>();
        before.add(new DrawOp.Shape(0, 1, 1, false, 0, 0));
        List<DrawOp> after = DrawOp.copyAll(before);
        after.add(new DrawOp.Shape(1, 1, 1, false, 0, 0));
        after.add(new DrawOp.Shape(2, 1, 1, false, 0, 0));
        assertEquals(2, DrawOpCodec.encodedPrefixes(before, after).size());
        // Something earlier changed: it counts as a single step.
        after.remove(0);
        assertEquals(1, DrawOpCodec.encodedPrefixes(before, after).size());
    }
}
