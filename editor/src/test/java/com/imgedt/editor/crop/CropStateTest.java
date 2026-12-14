package com.imgedt.editor.crop;

import android.graphics.RectF;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Robolectric JVM tests for CropState transform logic.
 * Uses Robolectric for android.graphics.Matrix and RectF stubs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CropStateTest {

    private static final float DELTA = 0.001f;

    private CropState state;

    @Before
    public void setUp() {
        state = new CropState(400, 300);
    }

    // --- Constructor ---

    @Test
    public void constructor_setsWidthHeight() {
        assertEquals(400, state.width, DELTA);
        assertEquals(300, state.height, DELTA);
    }

    @Test
    public void constructor_defaultState() {
        assertEquals(0, state.x, DELTA);
        assertEquals(0, state.y, DELTA);
        assertEquals(1.0f, state.scale, DELTA);
        assertEquals(1.0f, state.minimumScale, DELTA);
        assertEquals(0, state.rotation, DELTA);
        assertEquals(0, state.orientation);
        assertFalse(state.mirrored);
    }

    // --- getOrientedWidth / getOrientedHeight ---

    @Test
    public void getOrientedWidth_orientation0() {
        state.orientation = 0;
        assertEquals(400, state.getOrientedWidth(), DELTA);
        assertEquals(300, state.getOrientedHeight(), DELTA);
    }

    @Test
    public void getOrientedWidth_orientation90() {
        state.orientation = 90;
        assertEquals(300, state.getOrientedWidth(), DELTA);
        assertEquals(400, state.getOrientedHeight(), DELTA);
    }

    @Test
    public void getOrientedWidth_orientation180() {
        state.orientation = 180;
        assertEquals(400, state.getOrientedWidth(), DELTA);
        assertEquals(300, state.getOrientedHeight(), DELTA);
    }

    @Test
    public void getOrientedWidth_orientation270() {
        state.orientation = 270;
        assertEquals(300, state.getOrientedWidth(), DELTA);
        assertEquals(400, state.getOrientedHeight(), DELTA);
    }

    // --- translate ---

    @Test
    public void translate_updatesPosition() {
        state.translate(10, 20);
        assertEquals(10, state.x, DELTA);
        assertEquals(20, state.y, DELTA);
    }

    @Test
    public void translate_accumulates() {
        state.translate(10, 20);
        state.translate(5, 3);
        assertEquals(15, state.x, DELTA);
        assertEquals(23, state.y, DELTA);
    }

    // --- scale ---

    @Test
    public void scale_updatesScaleFactor() {
        state.scale(2.0f, 0, 0);
        assertEquals(2.0f, state.scale, DELTA);
    }

    @Test
    public void scale_multiplies() {
        state.scale(2.0f, 0, 0);
        state.scale(0.5f, 0, 0);
        assertEquals(1.0f, state.scale, DELTA);
    }

    // --- rotate ---

    @Test
    public void rotate_updatesRotation() {
        state.rotate(15, 0, 0);
        assertEquals(15, state.rotation, DELTA);
    }

    @Test
    public void rotate_accumulates() {
        state.rotate(15, 0, 0);
        state.rotate(10, 0, 0);
        assertEquals(25, state.rotation, DELTA);
    }

    // --- reset ---

    @Test
    public void reset_clearsAll() {
        state.translate(50, 60);
        state.rotate(30, 0, 0);
        state.orientation = 90;
        state.mirrored = true;

        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);

        assertEquals(0, state.x, DELTA);
        assertEquals(0, state.y, DELTA);
        assertEquals(0, state.rotation, DELTA);
        assertEquals(0, state.orientation);
        assertFalse(state.mirrored);
    }

    @Test
    public void reset_setsScaleToMinimum() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);

        // minimumScale = max(200/400, 150/300) = max(0.5, 0.5) = 0.5
        assertEquals(0.5f, state.minimumScale, DELTA);
        assertEquals(state.minimumScale, state.scale, DELTA);
    }

    // --- resetTransform ---

    @Test
    public void resetTransform_preservesOrientation() {
        state.orientation = 90;
        state.mirrored = true;
        state.translate(50, 60);
        state.rotate(30, 0, 0);

        RectF cropRect = new RectF(0, 0, 200, 150);
        state.resetTransform(cropRect);

        assertEquals(0, state.x, DELTA);
        assertEquals(0, state.y, DELTA);
        assertEquals(0, state.rotation, DELTA);
        assertEquals(90, state.orientation);
        assertTrue(state.mirrored);
    }

    @Test
    public void resetTransform_setsScaleToMinimum() {
        state.orientation = 90;
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.resetTransform(cropRect);

        // With orientation 90, orientedW=300, orientedH=400
        // minimumScale = max(200/300, 150/400) = max(0.667, 0.375) = 0.667
        assertEquals(0.667f, state.minimumScale, DELTA);
        assertEquals(state.minimumScale, state.scale, DELTA);
    }

    // --- updateMinimumScale ---

    @Test
    public void updateMinimumScale_landscape() {
        // 100x200 image, 300x200 crop -> max(300/100, 200/200) = 3.0
        CropState s = new CropState(100, 200);
        s.updateMinimumScale(new RectF(0, 0, 300, 200));
        assertEquals(3.0f, s.minimumScale, DELTA);
    }

    @Test
    public void updateMinimumScale_portrait() {
        // 200x100 image, 100x300 crop -> max(100/200, 300/100) = 3.0
        CropState s = new CropState(200, 100);
        s.updateMinimumScale(new RectF(0, 0, 100, 300));
        assertEquals(3.0f, s.minimumScale, DELTA);
    }

    @Test
    public void updateMinimumScale_nullCropRect_noChange() {
        float before = state.minimumScale;
        state.updateMinimumScale(null);
        assertEquals(before, state.minimumScale, DELTA);
    }

    @Test
    public void updateMinimumScale_zeroDimensions_noChange() {
        CropState s = new CropState(0, 0);
        float before = s.minimumScale;
        s.updateMinimumScale(new RectF(0, 0, 100, 100));
        assertEquals(before, s.minimumScale, DELTA);
    }

    @Test
    public void updateMinimumScale_withOrientation90() {
        CropState s = new CropState(100, 200);
        s.orientation = 90;
        // orientedW=200, orientedH=100
        s.updateMinimumScale(new RectF(0, 0, 200, 100));
        // max(200/200, 100/100) = 1.0
        assertEquals(1.0f, s.minimumScale, DELTA);
    }

    // --- hasChanges ---

    @Test
    public void hasChanges_afterReset_false() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        assertFalse(state.hasChanges());
    }

    @Test
    public void hasChanges_translated_true() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        state.translate(1, 0);
        assertTrue(state.hasChanges());
    }

    @Test
    public void hasChanges_rotated_true() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        state.rotate(1, 0, 0);
        assertTrue(state.hasChanges());
    }

    @Test
    public void hasChanges_mirrored_true() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        state.mirrored = true;
        assertTrue(state.hasChanges());
    }

    @Test
    public void hasChanges_orientationChanged_true() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        state.orientation = 90;
        assertTrue(state.hasChanges());
    }

    @Test
    public void hasChanges_belowEpsilon_false() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        // EPSILON is 0.00001f, translate by less than that
        state.x = 0.000005f;
        assertFalse(state.hasChanges());
    }

    @Test
    public void hasChanges_scaleAtMinimum_false() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        // scale == minimumScale, so |scale - minimumScale| < EPSILON
        assertFalse(state.hasChanges());
    }

    @Test
    public void hasChanges_scaleChanged_true() {
        RectF cropRect = new RectF(0, 0, 200, 150);
        state.reset(cropRect);
        state.scale(2.0f, 0, 0);
        assertTrue(state.hasChanges());
    }

    // --- keeping the frame inside the photo ---

    /** A 400 by 300 photo filling a 400 by 300 frame, tilted. */
    private CropState tilted(float degrees) {
        CropState s = new CropState(400, 300);
        s.resetTransform(new RectF(0, 0, 400, 300));
        s.rotate(degrees, 0, 0);
        return s;
    }

    private static RectF centred(float w, float h) {
        return new RectF(-w / 2, -h / 2, w / 2, h / 2);
    }

    @Test
    public void aTiltedPhotoLeavesTheCornersOfItsOldFrameEmpty() {
        assertTrue(tilted(0).covers(centred(400, 300)));
        assertFalse(tilted(10).covers(centred(400, 300)));
        assertFalse(tilted(-45).covers(centred(400, 300)));
    }

    @Test
    public void fittingZoomsATiltedPhotoUntilTheFrameIsCovered() {
        for (float degrees : new float[]{-90, -75, -45, -30, -5, 5, 20, 45, 60, 90}) {
            CropState s = tilted(degrees);
            s.fit(400, 300);
            assertTrue("empty corner at " + degrees, s.covers(centred(400, 300)));
            assertFalse("zoomed more than needed at " + degrees, s.covers(centred(402, 301.5f)));
        }
    }

    @Test
    public void fittingPushesADraggedPhotoBackOverTheFrame() {
        CropState s = tilted(15);
        s.fit(200, 150);
        s.translate(900, -700);
        s.fit(200, 150);
        assertTrue(s.covers(centred(200, 150)));
    }

    @Test
    public void aDraggedEdgeStopsAtThePhotosEdge() {
        CropState s = tilted(0);
        RectF from = new RectF(-100, -100, 100, 100);
        RectF got = s.limit(from, new RectF(-100, -100, 900, 100), false);
        assertEquals(200, got.right, 0.6f);
        assertEquals(-100, got.left, DELTA);
    }

    @Test
    public void oneEdgeStoppingLeavesTheOtherFree() {
        CropState s = tilted(0);
        RectF from = new RectF(-100, -100, 100, 100);
        RectF got = s.limit(from, new RectF(-100, -100, 900, 120), false);
        assertEquals(200, got.right, 0.6f);
        assertEquals(120, got.bottom, 0.6f);
    }

    @Test
    public void aLockedShapeStopsAsAWhole() {
        CropState s = tilted(0);
        RectF from = new RectF(-100, -100, 100, 100);
        RectF got = s.limit(from, new RectF(-100, -100, 500, 500), true);
        assertEquals(got.width(), got.height(), DELTA);
        assertEquals(150, got.bottom, 0.6f);
    }

    @Test
    public void aDraggedEdgeStopsAtATiltedEdgeToo() {
        CropState s = tilted(20);
        s.fit(200, 150);
        RectF got = s.limit(centred(200, 150), centred(800, 600), false);
        assertTrue(s.covers(got));
    }

    // --- flips, as seen on screen ---

    private float[] onScreen(CropState s, float px, float py) {
        android.graphics.Matrix m = new android.graphics.Matrix();
        if (s.mirrored) m.postScale(-1, 1);
        m.postRotate(s.orientation);
        m.postConcat(s.matrix);
        float[] p = {px, py};
        m.mapPoints(p);
        return p;
    }

    @Test
    public void flipsActOnWhatIsOnScreenHoweverThePhotoIsTurned() {
        for (int quarter = 0; quarter < 4; quarter++) {
            CropState s = tilted(12);
            s.orientation = quarter * 90;
            float[] was = onScreen(s, 50, 30);

            s.flipVertical();
            float[] flipped = onScreen(s, 50, 30);
            assertEquals(was[0], flipped[0], 0.01f);
            assertEquals(-was[1], flipped[1], 0.01f);

            s.flipHorizontal();
            float[] both = onScreen(s, 50, 30);
            assertEquals(-was[0], both[0], 0.01f);
            assertEquals(-was[1], both[1], 0.01f);
        }
    }

    @Test
    public void flippingTwiceGoesBack() {
        CropState s = tilted(12);
        s.flipVertical();
        s.flipVertical();
        assertEquals(0, s.orientation);
        assertFalse(s.mirrored);
        assertEquals(12, s.rotation, DELTA);
    }

    // --- Perspective ---

    /** Where a point of the photo, measured from its middle, shows on screen. */
    private static double[] shownAt(CropState s, double x, double y) {
        double[] p = s.upright().then(s.warp()).apply(x, y);
        float[] f = {(float) p[0], (float) p[1]};
        s.matrix.mapPoints(f);
        return new double[]{f[0], f[1]};
    }

    private CropState tilted() {
        state.resetTransform(new RectF(-200, -150, 200, 150));
        state.vertical = 20;
        state.horizontal = -10;
        state.fit(400, 300);
        return state;
    }

    @Test
    public void afterATiltTheFrameIsStillAllPhoto() {
        CropState s = tilted();
        assertTrue(s.covers(new RectF(-200, -150, 200, 150)));
        assertTrue("zoomed in to hide the empty corners", s.scale > 1.02f);
        assertTrue(s.hasChanges());
    }

    @Test
    public void aFlipMirrorsATiltedPhotoExactly() {
        CropState s = tilted();
        double[] before = shownAt(s, 120, -90);
        s.flipHorizontal();
        double[] after = shownAt(s, 120, -90);
        assertEquals(-before[0], after[0], 0.01);
        assertEquals(before[1], after[1], 0.01);
    }

    @Test
    public void aQuarterTurnKeepsTheCorrection() {
        CropState s = tilted();
        double[] a = shownAt(s, -100, -80), b = shownAt(s, 100, -80), c = shownAt(s, -100, 80);
        double before = Math.hypot(b[0] - a[0], b[1] - a[1]) / Math.hypot(c[0] - a[0], c[1] - a[1]);
        s.quarterTurn(-90);
        s.resetTransform(new RectF(-150, -200, 150, 200));
        a = shownAt(s, -100, -80);
        b = shownAt(s, 100, -80);
        c = shownAt(s, -100, 80);
        assertEquals(before, Math.hypot(b[0] - a[0], b[1] - a[1]) / Math.hypot(c[0] - a[0], c[1] - a[1]), 0.001);
    }

    @Test
    public void aQuarterTurnMovesVerticalAndHorizontalToEachOthersDial() {
        for (int degrees : new int[]{-90, 90}) {
            CropState s = tilted();
            float scale = (float) s.scale;
            s.matrix.setScale(scale, scale);
            double[] was = shownAt(s, 120, -90);
            s.quarterTurn(degrees);
            assertEquals(degrees < 0 ? -10 : 10, s.vertical, DELTA);
            assertEquals(degrees < 0 ? -20 : 20, s.horizontal, DELTA);
            // The photo's point, turned with the photo, shows where the turn takes it.
            double[] now = shownAt(s, 120, -90);
            int side = degrees < 0 ? -1 : 1;
            assertEquals(-side * was[1], now[0], 0.01);
            assertEquals(side * was[0], now[1], 0.01);
        }
    }

    @Test
    public void takingTheCornersAwayBringsBackWhatWasThere() {
        CropState s = tilted();
        double[] was = shownAt(s, 120, -90);
        s.cornered(Homography.scale(1.2, 0.8));
        assertTrue(s.isCornered());
        assertEquals(0, s.vertical, DELTA);
        s.uncorner();
        assertFalse(s.isCornered());
        assertEquals(20, s.vertical, DELTA);
        assertEquals(-10, s.horizontal, DELTA);
        assertEquals(was[0], shownAt(s, 120, -90)[0], 0.01);
        assertEquals(was[1], shownAt(s, 120, -90)[1], 0.01);
    }

    @Test
    public void cornersCanStillBeTakenAwayAfterFlipsAndTurns() {
        state.resetTransform(new RectF(-200, -150, 200, 150));
        state.cornered(Homography.scale(1.2, 0.8));
        state.flipHorizontal();
        state.quarterTurn(-90);
        state.uncorner();
        assertTrue(state.warp().isIdentity());
    }

    @Test
    public void everyMixOfDialsLeavesNoEmptyCorner() {
        for (int v = -30; v <= 30; v += 10) {
            for (int h = -30; h <= 30; h += 10) {
                CropState s = new CropState(800, 600);
                s.resetTransform(new RectF(-200, -150, 200, 150));
                s.vertical = v;
                s.horizontal = h;
                s.fit(400, 300);
                assertTrue(v + " " + h, s.covers(new RectF(-200, -150, 200, 150)));
            }
        }
    }
}
