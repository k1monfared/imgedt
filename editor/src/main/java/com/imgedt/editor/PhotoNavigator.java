package com.imgedt.editor;

import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The photos around the one being edited, in the gallery's order, so a swipe in the
 * editor can move to the next or previous photo. The gallery hands over its list
 * when it opens a photo. It lives only as long as the app's process; after Android
 * closes the app the editor simply has no neighbours to swipe to.
 */
public final class PhotoNavigator {

    private static List<Uri> photos = Collections.emptyList();

    private PhotoNavigator() {
    }

    /** The photos in the order the gallery shows them, newest first. */
    public static synchronized void setPhotos(List<Uri> inOrder) {
        photos = inOrder == null ? Collections.<Uri>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(inOrder));
    }

    /** Forgets the list, for a photo opened from somewhere other than the gallery. */
    public static synchronized void clear() {
        photos = Collections.emptyList();
    }

    /**
     * The photo {@code step} places after {@code current} (+1 the next, older one; -1 the
     * previous, newer one), or null at either end or when the photo isn't in the list.
     */
    public static synchronized Uri neighbor(Uri current, int step) {
        if (current == null) return null;
        int i = photos.indexOf(current);
        if (i < 0) return null;
        int j = i + step;
        return j >= 0 && j < photos.size() ? photos.get(j) : null;
    }

    /** True when the photo has a neighbour on either side. */
    public static synchronized boolean canMove(Uri current) {
        return neighbor(current, 1) != null || neighbor(current, -1) != null;
    }
}
