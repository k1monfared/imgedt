package com.imgedt.app.gallery;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * One of ten colors for each album, so a photo's album shows on its thumbnail in All
 * photos. Albums take the colors in the order of their names, so the first ten never
 * share one. The camera's photos are in no album and get none.
 */
public final class AlbumColors {

    /** Ten colors that stay apart on a dark background and for most color vision. */
    public static final int[] PALETTE = {
            0xFFE6194B, // red
            0xFF3CB44B, // green
            0xFFFFE119, // yellow
            0xFF4363D8, // blue
            0xFFF58231, // orange
            0xFF911EB4, // purple
            0xFF42D4F4, // cyan
            0xFFF032E6, // magenta
            0xFFBFEF45, // lime
            0xFFFABED4, // pink
    };

    private final Map<String, Integer> byDir = new HashMap<>();

    /** @param photos every photo; their directories are the albums */
    public AlbumColors(List<PhotoItem> photos) {
        TreeSet<String> dirs = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (PhotoItem p : photos) {
            if (!isCamera(p.dir)) dirs.add(p.dir);
        }
        int i = 0;
        for (String dir : dirs) byDir.put(dir.toLowerCase(java.util.Locale.ROOT), PALETTE[i++ % PALETTE.length]);
    }

    /** The color of the album {@code dir} is, or 0 for the camera and unknown folders. */
    public int colorOf(String dir) {
        Integer c = dir == null ? null : byDir.get(dir.toLowerCase(java.util.Locale.ROOT));
        return c == null ? 0 : c;
    }

    /** The camera's own folders: DCIM/Camera and the numbered ones like DCIM/100ANDRO. */
    public static boolean isCamera(String dir) {
        if (dir == null || dir.isEmpty()) return true;
        return dir.equals("DCIM/") || dir.startsWith("DCIM/Camera/") || dir.matches("DCIM/\\d{3}\\w*/");
    }
}
