package com.imgedt.editor.crop;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The math behind perspective correction. No Android needed. */
public class PerspectiveTest {

    private static final double W = 400, H = 300;

    private static double width(Homography h, double y) {
        return h.apply(W / 2, y)[0] - h.apply(-W / 2, y)[0];
    }

    private static double height(Homography h, double x) {
        return h.apply(x, H / 2)[1] - h.apply(x, -H / 2)[1];
    }

    @Test
    public void noSliderTurnedLeavesThePhotoAlone() {
        assertTrue(Perspective.sliders(0, 0, 0, W, H).isIdentity());
    }

    @Test
    public void verticalWidensTheTopAndHorizontalTheRight() {
        Homography v = Perspective.sliders(15, 0, 0, W, H);
        assertTrue(width(v, -H / 2) > width(v, H / 2) * 1.05);
        Homography h = Perspective.sliders(0, 15, 0, W, H);
        assertTrue(height(h, W / 2) > height(h, -W / 2) * 1.05);
    }

    @Test
    public void theMiddleStaysInTheMiddle() {
        double[] m = Perspective.sliders(20, -12, 5, W, H).apply(0, 0);
        assertEquals(0, m[0], 1e-6);
        assertEquals(0, m[1], 1e-6);
    }

    @Test
    public void fourPointsMapOntoFourPoints() {
        double[] from = {-100, -80, 90, -60, 110, 70, -120, 90};
        double[] to = {-50, -40, 50, -40, 50, 40, -50, 40};
        Homography h = Homography.quadToQuad(from, to);
        for (int i = 0; i < 8; i += 2) {
            double[] p = h.apply(from[i], from[i + 1]);
            assertEquals(to[i], p[0], 1e-6);
            assertEquals(to[i + 1], p[1], 1e-6);
            double[] back = h.inverse().apply(p[0], p[1]);
            assertEquals(from[i], back[0], 1e-6);
        }
    }

    /** A rectangle in space, turned and seen by a pinhole camera: TL, TR, BR, BL. */
    private static double[] seen(double wide, double high, double pitch, double yaw, double focal) {
        double[] out = new double[8];
        double[][] c = {{-wide / 2, -high / 2}, {wide / 2, -high / 2}, {wide / 2, high / 2}, {-wide / 2, high / 2}};
        for (int i = 0; i < 4; i++) {
            double x = c[i][0] * Math.cos(yaw), z = -c[i][0] * Math.sin(yaw), y = c[i][1];
            double y2 = y * Math.cos(pitch) - z * Math.sin(pitch);
            double z2 = y * Math.sin(pitch) + z * Math.cos(pitch) + 1000;
            out[2 * i] = focal * x / z2;
            out[2 * i + 1] = focal * y2 / z2;
        }
        return out;
    }

    @Test
    public void theRealShapeOfAPageIsFoundFromASlantedView() {
        double[] quad = seen(210, 297, 0.6, 0.4, 500);
        assertEquals(210.0 / 297, Perspective.shape(quad, 400, 533), 0.01);
    }

    @Test
    public void aRectangleSeenStraightOnKeepsItsShape() {
        double[] quad = {-80, -50, 80, -50, 80, 50, -80, 50};
        assertEquals(1.6, Perspective.shape(quad, 400, 300), 0.001);
    }

    @Test
    public void flatteningPutsTheCornersOnAnUprightRectangle() {
        double[] quad = seen(300, 200, 0.5, -0.3, 500);
        Perspective.Flat flat = Perspective.flatten(quad, 400, 300, true);
        double[] tl = flat.map.apply(quad[0], quad[1]), br = flat.map.apply(quad[4], quad[5]);
        assertEquals(-flat.width / 2, tl[0], 1e-6);
        assertEquals(-flat.height / 2, tl[1], 1e-6);
        assertEquals(flat.width / 2, br[0], 1e-6);
        assertEquals(1.5, flat.width / flat.height, 0.02);
    }

    @Test
    public void crossedCornersAreRefused() {
        assertFalse(Perspective.isConvex(new double[]{0, 0, 10, 10, 10, 0, 0, 10}));
        assertFalse(Perspective.isConvex(new double[]{0, 0, 10, 0, 2, 2, 0, 10}));
        assertTrue(Perspective.isConvex(new double[]{0, 0, 10, 0, 12, 9, -1, 10}));
    }

    /** The lines of a wall with a grid on it, as the given camera tilt would show them. */
    private static List<double[]> grid(double roll, double vertical, double horizontal) {
        Homography distort = Perspective.levelled(roll, vertical, horizontal, W, H).inverse();
        List<double[]> lines = new ArrayList<>();
        for (int i = -2; i <= 2; i++) {
            double x = i * 60, y = i * 45;
            double[] a = distort.apply(x, -100), b = distort.apply(x, 100);
            double[] c = distort.apply(-130, y), d = distort.apply(130, y);
            lines.add(new double[]{a[0], a[1], b[0], b[1]});
            lines.add(new double[]{c[0], c[1], d[0], d[1]});
        }
        return lines;
    }

    @Test
    public void autoFindsTheTiltThatSquaresAGrid() {
        double[] found = AutoPerspective.solve(grid(4, 14, -6), W, H);
        assertNotNull(found);
        assertEquals(4, found[0], 0.7);
        assertEquals(14, found[1], 1.5);
        assertEquals(-6, found[2], 1.5);
    }

    @Test
    public void autoIgnoresSlantedLinesThatAreNotPartOfTheGrid() {
        List<double[]> lines = grid(-3, 10, 0);
        lines.add(new double[]{-150, -100, 20, 90});
        lines.add(new double[]{-20, 100, 160, -40});
        double[] found = AutoPerspective.solve(lines, W, H);
        assertEquals(-3, found[0], 0.7);
        assertEquals(10, found[1], 1.5);
    }

    @Test
    public void autoDoesNotTurnAStreetSidewaysForItsRecedingLines() {
        List<double[]> lines = new ArrayList<>();
        for (int i = -2; i <= 2; i++) lines.add(new double[]{i * 60, -100, i * 60, 100});
        // Kerbs and roof lines running to a point off to the right.
        for (double y : new double[]{-120, -70, 60, 130}) {
            lines.add(new double[]{-180, y, 80, y * 0.6});
        }
        double[] found = AutoPerspective.solve(lines, W, H);
        assertEquals(0, found[2], 0.5);
        assertEquals(0, found[0], 0.7);
    }

    @Test
    public void autoGivesUpWithoutEnoughLines() {
        assertNull(AutoPerspective.solve(new ArrayList<double[]>(), W, H));
    }

    @Test
    public void linesAreFoundInAPicture() {
        int w = 200, h = 160;
        int[] gray = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) gray[y * w + x] = x < 60 + y * 0.2 ? 30 : 220;
        }
        List<double[]> lines = LineFinder.find(gray, w, h);
        assertFalse(lines.isEmpty());
        double[] line = lines.get(0);
        double slope = (line[2] - line[0]) / (line[3] - line[1]);
        assertEquals(0.2, slope, 0.02);
        assertTrue(Math.abs(line[3] - line[1]) > 100);
    }
}
