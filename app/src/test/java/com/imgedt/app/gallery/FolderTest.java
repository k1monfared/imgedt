package com.imgedt.app.gallery;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FolderTest {

    private static PhotoItem p(long id, String dir, long date) {
        return new PhotoItem(id, dir, date, 0);
    }

    private static String describe(List<Object> items) {
        List<String> out = new ArrayList<>();
        for (Object o : items) {
            out.add(o instanceof Folder ? "[" + ((Folder) o).name + "]" : String.valueOf(((PhotoItem) o).id));
        }
        return out.toString();
    }

    @Test
    public void cameraPhotosAreLooseAndFoldersSitAtTheirNewestPhoto() {
        Folder root = Folder.tree(Arrays.asList(
                p(1, "DCIM/Camera/", 500), p(2, "Pictures/Trips/", 400), p(3, "DCIM/Camera/", 300),
                p(4, "Download/", 200), p(5, "Pictures/Trips/", 100), p(6, "DCIM/100ANDRO/", 50),
                p(7, "Pictures/", 40), p(8, "DCIM/", 30), p(9, "", 20)));
        assertEquals("[1, [Trips], 3, [Download], 6, 7, 8, 9]", describe(root.items()));
    }

    @Test
    public void subfoldersSitInsideTheirFolder() {
        Folder root = Folder.tree(Arrays.asList(
                p(1, "Pictures/Trips/Japan/", 500), p(2, "Pictures/Trips/", 400)));
        assertEquals("[[Trips]]", describe(root.items()));
        Folder trips = root.find("Trips");
        assertEquals("[[Japan], 2]", describe(trips.items()));
        assertEquals(2, trips.count());
        assertEquals(1, trips.cover().id);
        assertEquals(500, trips.newest());
        assertEquals("[1]", describe(root.find("Trips/Japan").items()));
    }

    @Test
    public void appFoldersUseTheirOwnName() {
        Folder root = Folder.tree(Collections.singletonList(
                p(1, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/", 5)));
        assertEquals("[[WhatsApp Images]]", describe(root.items()));
    }

    @Test
    public void aMissingFolderIsNotFound() {
        Folder root = Folder.tree(Collections.<PhotoItem>emptyList());
        assertNull(root.find("Gone"));
        assertEquals(root, root.find(""));
    }

    @Test
    public void photosCanMoveToAnyFolderUnderPicturesOrDcim() {
        java.util.Map<String, String> to = Folder.destinations(Arrays.asList(
                p(1, "Pictures/Trips/Japan/", 5), p(2, "Download/", 4), p(3, "DCIM/Screenshots/", 3),
                p(4, "Pictures/Screenshots/", 2), p(5, "Pictures/", 1)));
        assertEquals("{Camera=DCIM/Camera/, DCIM/Screenshots=DCIM/Screenshots/, Pictures=Pictures/, "
                + "Pictures/Screenshots=Pictures/Screenshots/, Trips / Japan=Pictures/Trips/Japan/}",
                to.toString());
    }

    @Test
    public void albumsListEveryFolderThatHoldsPhotosSideBySide() {
        Folder root = Folder.tree(Arrays.asList(
                p(1, "Pictures/Trips/Japan/", 500), p(2, "Download/", 400), p(3, "DCIM/Camera/", 300),
                p(4, "Pictures/Trips/", 200), p(5, "Pictures/Work/Old/", 100)));
        List<String> names = new ArrayList<>();
        for (Folder album : root.albums("Camera")) {
            names.add(album.name + " " + album.count() + " " + describe(album.items()));
        }
        // "Work" holds nothing itself, so only the folder inside it is listed.
        assertEquals("[Trips / Japan 1 [1], Download 1 [2], Camera 1 [3], Trips 1 [4], Work / Old 1 [5]]",
                names.toString());
    }

    @Test
    public void selectingAFolderTakesEveryPhotoInAndBelowIt() {
        Folder root = Folder.tree(Arrays.asList(
                p(1, "Pictures/Trips/Japan/", 500), p(2, "Pictures/Trips/", 400), p(3, "Download/", 300)));
        List<Long> ids = new ArrayList<>();
        for (PhotoItem photo : root.find("Trips").all()) ids.add(photo.id);
        assertEquals(Arrays.asList(1L, 2L), ids);
    }
}
