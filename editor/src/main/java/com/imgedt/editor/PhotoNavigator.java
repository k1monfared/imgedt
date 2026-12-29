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
    /** The photo the editor last moved to by a swipe, for the gallery to show. */
    private static Uri lastShown;

    private PhotoNavigator() {
    }

    /** Notes the photo a swipe in the editor moved to. */
    public static synchronized void shown(Uri uri) {
        lastShown = uri;
    }

    /** The photo the editor last swiped to, once, or null when there was no swipe. */
    public static synchronized Uri takeLastShown() {
        Uri u = lastShown;
        lastShown = null;
        return u;
    }

    /** The photos in the order the gallery shows them, newest first. */
    public static synchronized void setPhotos(List<Uri> inOrder) {
        photos = inOrder == null ? Collections.<Uri>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(inOrder));
    }

    /** The photo's edits moved to a copy: it takes the same place. */
    public static synchronized void replace(Uri from, Uri to) {
        List<Uri> next = new ArrayList<>(photos);
        int i = next.indexOf(from);
        if (i < 0) return;
        next.set(i, to);
        photos = Collections.unmodifiableList(next);
    }

    /** Drops a deleted photo. */
    public static synchronized void remove(Uri uri) {
        List<Uri> next = new ArrayList<>(photos);
        next.remove(uri);
        photos = Collections.unmodifiableList(next);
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
