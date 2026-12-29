package com.imgedt.app.gallery;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class AlbumColorsTest {

    private static PhotoItem in(String dir) {
        return new PhotoItem(dir.hashCode(), dir, 0, 0);
    }

    @Test
    public void theCameraHasNoColor() {
        AlbumColors colors = new AlbumColors(Arrays.asList(in("DCIM/Camera/"), in("DCIM/100ANDRO/"), in("Pictures/Trip/")));
        assertEquals(0, colors.colorOf("DCIM/Camera/"));
        assertEquals(0, colors.colorOf("DCIM/100ANDRO/"));
        assertNotEquals(0, colors.colorOf("Pictures/Trip/"));
    }

    @Test
    public void tenAlbumsGetTenColors() {
        List<PhotoItem> photos = new ArrayList<>();
        for (int i = 0; i < 10; i++) photos.add(in("Pictures/Album " + i + "/"));
        AlbumColors colors = new AlbumColors(photos);
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 10; i++) seen.add(colors.colorOf("Pictures/Album " + i + "/"));
        assertEquals(10, seen.size());
        assertTrue(!seen.contains(0));
    }

    @Test
    public void colorsGoByNameNotByOrderOfPhotos() {
        AlbumColors a = new AlbumColors(Arrays.asList(in("Pictures/B/"), in("Pictures/A/")));
        AlbumColors b = new AlbumColors(Arrays.asList(in("Pictures/A/"), in("Pictures/B/")));
        assertEquals(a.colorOf("Pictures/A/"), b.colorOf("Pictures/A/"));
        assertEquals(AlbumColors.PALETTE[0], a.colorOf("Pictures/A/"));
    }
}
