package com.imgedt.editor.crop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Perspective correction as it comes out of a real crop. */
@RunWith(AndroidJUnit4.class)
public class PerspectiveCropTest {

    private CropView cropView;
    private CropAreaView areaView;

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            cropView = new CropView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            areaView = new CropAreaView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            int w = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
            int h = View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY);
            areaView.measure(w, h);
            areaView.layout(0, 0, 1080, 1600);
            cropView.setAreaView(areaView);
        });
    }

    private void show(Bitmap photo) {
        cropView.setBitmap(photo);
        areaView.calculateInitialRect((float) photo.getWidth() / photo.getHeight());
        cropView.resetToFit(areaView.getCropRect());
    }

    /** A green four-cornered shape on red, corners top left, top right, bottom right, bottom left. */
    private static final float[] SHAPE = {160, 100, 620, 160, 560, 500, 220, 440};

    private static Bitmap slanted() {
        Bitmap photo = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(photo);
        canvas.drawColor(Color.RED);
        Path path = new Path();
        path.moveTo(SHAPE[0], SHAPE[1]);
        for (int i = 2; i < 8; i += 2) path.lineTo(SHAPE[i], SHAPE[i + 1]);
        path.close();
        Paint paint = new Paint();
        paint.setColor(Color.GREEN);
        canvas.drawPath(path, paint);
        return photo;
    }

    private static int count(Bitmap b, int color) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 4) {
            for (int x = 0; x < b.getWidth(); x += 4) {
                if (b.getPixel(x, y) == color) n++;
            }
        }
        return n;
    }

    @Test
    public void fourCornersFillTheResult() {
        show(slanted());
        // Measured from the middle of the photo, as the corners view gives them.
        double[] quad = new double[8];
        for (int i = 0; i < 8; i += 2) {
            quad[i] = SHAPE[i] - 400;
            quad[i + 1] = SHAPE[i + 1] - 300;
        }
        assertTrue(cropView.flatten(quad));
        Bitmap out = cropView.cropBitmap(slanted(), Color.BLACK, 4096);
        int samples = ((out.getWidth() + 3) / 4) * ((out.getHeight() + 3) / 4);
        assertTrue("only the shape is left", count(out, Color.GREEN) > samples * 0.96);
        assertTrue("about the size the shape was", out.getWidth() > 300 && out.getWidth() < 700);
    }

    @Test
    public void crossedCornersChangeNothing() {
        show(slanted());
        assertFalse(cropView.flatten(new double[]{-100, -100, 100, 100, 100, -100, -100, 100}));
        assertFalse(cropView.hasChanges());
    }

    @Test
    public void aTiltLeavesNoEmptyCorners() {
        Bitmap photo = slanted();
        show(photo);
        for (int which : new int[]{CropView.VERTICAL, CropView.HORIZONTAL, CropView.SHEAR}) {
            cropView.beginTilt();
            cropView.setTilt(which, 18);
            assertTrue(cropView.hasChanges());
            assertEquals(0, count(cropView.cropBitmap(photo, Color.BLACK, 4096), Color.BLACK));
        }
    }

    @Test
    public void turningATiltBackAlsoUndoesItsZoom() {
        show(slanted());
        float before = cropView.getState().scale;
        cropView.beginTilt();
        cropView.setTilt(CropView.VERTICAL, 25);
        assertTrue(cropView.getState().scale > before * 1.02f);
        cropView.setTilt(CropView.VERTICAL, 0);
        assertEquals(before, cropView.getState().scale, 0.001f);
    }

    @Test
    public void autoLevelsALeaningPicture() {
        Bitmap photo = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(photo);
        canvas.drawColor(Color.WHITE);
        canvas.rotate(6, 400, 300);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.DKGRAY);
        for (int x = 160; x <= 640; x += 120) canvas.drawRect(x, 120, x + 30, 480, paint);
        show(photo);
        assertTrue(cropView.level(CropView.edges(photo)));
        assertEquals(-6, cropView.getState().rotation, 1.0f);
        assertFalse(cropView.isLevel());
    }

    @Test
    public void resettingOneDialLeavesTheOthers() {
        show(slanted());
        cropView.beginTilt();
        cropView.setTilt(CropView.VERTICAL, 20);
        float tilted = cropView.getState().scale;
        cropView.setFreeRotation(7);
        cropView.beginTilt();
        cropView.setTilt(CropView.SHEAR, 10);

        cropView.resetDial(CropView.SHEAR);
        assertEquals(0, cropView.getState().shear, 0f);
        assertEquals(20, cropView.getState().vertical, 0f);
        assertEquals(7, cropView.getState().rotation, 0.001f);

        cropView.resetDial(0);
        assertEquals(0, cropView.getState().rotation, 0.001f);
        assertEquals(20, cropView.getState().vertical, 0f);
        assertEquals("the zoom rotating needed goes too", tilted, cropView.getState().scale, 0.001f);

        cropView.resetDial(CropView.VERTICAL);
        assertFalse(cropView.hasChanges());
    }

    @Test
    public void takingTheCornersAwayLeavesTheUntouchedPhoto() {
        show(slanted());
        assertTrue(cropView.flatten(new double[]{-240, -200, 220, -140, 160, 200, -180, 140}));
        assertTrue(cropView.hasChanges());
        cropView.resetCorners();
        assertFalse(cropView.hasChanges());
    }

    @Test
    public void takingTheCornersAwayBringsTheRotationBack() {
        show(slanted());
        cropView.setFreeRotation(5);
        assertTrue(cropView.flatten(new double[]{-240, -200, 220, -140, 160, 200, -180, 140}));
        cropView.resetCorners();
        assertEquals(5, cropView.getState().rotation, 0.001f);
    }
}
