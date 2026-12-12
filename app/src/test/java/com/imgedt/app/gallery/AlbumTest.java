package com.imgedt.app.gallery;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class AlbumTest {

    private static PhotoItem p(long id, long bucket, String name, long date) {
        return new PhotoItem(id, bucket, name, date);
    }

    @Test
    public void allPhotosComesFirstWithEverything() {
        List<PhotoItem> photos = Arrays.asList(p(1, 10, "Camera", 300), p(2, 20, "Screenshots", 200));
        List<Album> albums = Album.group(photos, "All photos");
        assertEquals(3, albums.size());
        assertEquals(Album.ALL, albums.get(0).id);
        assertEquals("All photos", albums.get(0).name);
        assertSame(photos, albums.get(0).photos);
    }

    @Test
    public void albumsOrderedByNewestPhoto() {
        List<PhotoItem> photos = Arrays.asList(
                p(1, 10, "Camera", 100),
                p(2, 20, "Screenshots", 500),
                p(3, 10, "Camera", 50),
                p(4, 30, "Download", 300));
        List<Album> albums = Album.group(photos, "All");
        assertEquals("Screenshots", albums.get(1).name);
        assertEquals("Download", albums.get(2).name);
        assertEquals("Camera", albums.get(3).name);
        assertEquals(2, albums.get(3).photos.size());
        assertEquals(1, albums.get(3).photos.get(0).id);
    }

    @Test
    public void missingFolderNameBecomesOther() {
        List<Album> albums = Album.group(Collections.singletonList(p(1, 5, null, 1)), "All");
        assertEquals("Other", albums.get(1).name);
    }

    @Test
    public void emptyGalleryHasOnlyAllPhotos() {
        List<Album> albums = Album.group(Collections.<PhotoItem>emptyList(), "All");
        assertEquals(1, albums.size());
        assertEquals(0, albums.get(0).photos.size());
    }
}
