package com.imgedt.editor.ocr;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TextBoxTest {

    private static final float E = 0.01f;

    @Test
    public void spanningGivesTheBoxBetweenTwoPoints() {
        TextBox b = TextBox.spanning(110, 80, 10, 20);
        assertArrayEquals(new float[]{10, 20, 110, 20, 110, 80, 10, 80}, b.corners(), E);
    }

    @Test
    public void aQuarterTurnSwapsTheSides() {
        TextBox b = new TextBox(50, 50, 40, 20, 90);
        float[] c = b.corners();
        // Top left goes to the top right of the centre, clockwise on screen.
        assertEquals(60, c[0], E);
        assertEquals(30, c[1], E);
        assertTrue(b.contains(50, 68));
        assertFalse(b.contains(68, 50));
    }

    @Test
    public void localAndWorldAreEachOthersInverse() {
        TextBox b = new TextBox(12, -7, 30, 10, 33);
        float[] w = b.toWorld(4, -3);
        float[] l = b.toLocal(w[0], w[1]);
        assertEquals(4, l[0], E);
        assertEquals(-3, l[1], E);
    }

    @Test
    public void draggingACornerKeepsTheOppositeOneInPlace() {
        TextBox b = new TextBox(100, 100, 80, 40, 25);
        float[] before = b.corners();
        // Move the bottom right corner out along the box's own axes.
        float[] target = b.toWorld(60, 35);
        b.dragCorner(2, target[0], target[1], 5);
        float[] after = b.corners();
        assertEquals(before[0], after[0], E);
        assertEquals(before[1], after[1], E);
        assertEquals(100, b.width, E);
        assertEquals(55, b.height, E);
        assertEquals(25, b.angle, E);
    }

    @Test
    public void aCornerDraggedPastTheOtherStopsAtTheSmallestSize() {
        TextBox b = new TextBox(0, 0, 50, 50, 0);
        b.dragCorner(2, -100, -100, 10);
        assertEquals(10, b.width, E);
        assertEquals(10, b.height, E);
        assertEquals(-20, b.cx, E); // the top left corner, at -25, stays
    }

    @Test
    public void theKnobTurnsTheBoxTowardsTheFinger() {
        TextBox b = new TextBox(0, 0, 50, 20, 0);
        b.turnTowards(10, -10); // up and to the right: 45 degrees clockwise
        assertEquals(45, b.angle, E);
        b.turnTowards(0, 10); // straight down
        assertEquals(180, b.angle, E);
    }

    @Test
    public void nearlyStraightSettlesOnStraight() {
        assertEquals(0, TextBox.snap(2.5f), E);
        assertEquals(90, TextBox.snap(88f), E);
        assertEquals(10, TextBox.snap(10f), E);
        assertEquals(-170, TextBox.snap(190f), E);
    }

    @Test
    public void smallSelectionsAreReadLarger() {
        assertEquals(4f, TextBox.readScale(300, 20, 160, 4, 4096), E);
        assertEquals(2f, TextBox.readScale(300, 80, 160, 4, 4096), E);
        assertEquals(1f, TextBox.readScale(1000, 800, 160, 4, 4096), E);
    }

    @Test
    public void theReadCopyStaysUnderItsLongestSide() {
        float k = TextBox.readScale(3000, 30, 160, 4, 4096);
        assertEquals(4096f / 3000f, k, E);
        assertEquals(1f, TextBox.readScale(8000, 6000, 160, 4, 4096) * 8000 / 4096f, E);
    }

    @Test
    public void aPointOfTheCopyMapsBackOntoThePhoto() {
        TextBox b = new TextBox(200, 100, 60, 20, 30);
        float k = 3;
        // The copy's top left corner is the box's top left corner.
        float[] p = b.fromCopy(0, 0, k);
        float[] c = b.corners();
        assertEquals(c[0], p[0], E);
        assertEquals(c[1], p[1], E);
        // Its middle is the box's centre.
        float[] m = b.fromCopy(b.width * k / 2f, b.height * k / 2f, k);
        assertEquals(200, m[0], E);
        assertEquals(100, m[1], E);
    }

    @Test
    public void cornerNearFindsTheClosest() {
        TextBox b = TextBox.spanning(0, 0, 100, 50);
        assertEquals(2, b.cornerNear(98, 53, 10));
        assertEquals(-1, b.cornerNear(50, 25, 10));
    }
}
