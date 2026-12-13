package com.imgedt.editor;

import android.net.Uri;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
// Robolectric 4.12 runs up to API 34; the app targets 35.
@Config(sdk = 34)
public class PhotoNavigatorTest {

    private static final Uri A = Uri.parse("content://media/external/images/media/3");
    private static final Uri B = Uri.parse("content://media/external/images/media/2");
    private static final Uri C = Uri.parse("content://media/external/images/media/1");
    private static final Uri OTHER = Uri.parse("content://media/external/images/media/9");

    @After
    public void tearDown() {
        PhotoNavigator.clear();
    }

    @Test
    public void nextAndPreviousFollowTheGalleryOrder() {
        PhotoNavigator.setPhotos(Arrays.asList(A, B, C));
        assertEquals(C, PhotoNavigator.neighbor(B, 1));
        assertEquals(A, PhotoNavigator.neighbor(B, -1));
    }

    @Test
    public void stopsAtEitherEnd() {
        PhotoNavigator.setPhotos(Arrays.asList(A, B, C));
        assertNull(PhotoNavigator.neighbor(A, -1));
        assertNull(PhotoNavigator.neighbor(C, 1));
        assertTrue(PhotoNavigator.canMove(A));
        assertTrue(PhotoNavigator.canMove(C));
    }

    @Test
    public void photoNotInTheListHasNoNeighbours() {
        PhotoNavigator.setPhotos(Arrays.asList(A, B, C));
        assertNull(PhotoNavigator.neighbor(OTHER, 1));
        assertFalse(PhotoNavigator.canMove(OTHER));
        assertFalse(PhotoNavigator.canMove(null));
    }

    @Test
    public void singlePhotoOrClearedListCannotMove() {
        PhotoNavigator.setPhotos(Arrays.asList(A));
        assertFalse(PhotoNavigator.canMove(A));
        PhotoNavigator.setPhotos(Arrays.asList(A, B));
        PhotoNavigator.clear();
        assertFalse(PhotoNavigator.canMove(A));
        PhotoNavigator.setPhotos(null);
        assertFalse(PhotoNavigator.canMove(A));
    }
}
