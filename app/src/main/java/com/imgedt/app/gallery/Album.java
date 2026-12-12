package com.imgedt.app.gallery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A folder of photos (camera, screenshots, downloads...) or "All photos". */
public final class Album {
    public static final long ALL = Long.MIN_VALUE;

    public final long id;
    public final String name;
    public final List<PhotoItem> photos;

    public Album(long id, String name, List<PhotoItem> photos) {
        this.id = id;
        this.name = name;
        this.photos = photos;
    }

    /**
     * Groups photos into albums. The first album is "All photos"; the others follow
     * in order of their newest photo, the way Telegram's gallery lists them.
     * Photos keep their order inside each album.
     */
    public static List<Album> group(List<PhotoItem> photos, String allName) {
        Map<Long, List<PhotoItem>> byBucket = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, Long> newest = new LinkedHashMap<>();
        for (PhotoItem p : photos) {
            List<PhotoItem> list = byBucket.get(p.bucketId);
            if (list == null) {
                list = new ArrayList<>();
                byBucket.put(p.bucketId, list);
                names.put(p.bucketId, p.bucketName == null || p.bucketName.isEmpty()
                        ? "Other" : p.bucketName);
                newest.put(p.bucketId, p.date);
            }
            list.add(p);
            if (p.date > newest.get(p.bucketId)) newest.put(p.bucketId, p.date);
        }
        List<Long> ids = new ArrayList<>(byBucket.keySet());
        Collections.sort(ids, new Comparator<Long>() {
            @Override
            public int compare(Long a, Long b) {
                return Long.compare(newest.get(b), newest.get(a));
            }
        });
        List<Album> out = new ArrayList<>();
        out.add(new Album(ALL, allName, photos));
        for (Long id : ids) out.add(new Album(id, names.get(id), byBucket.get(id)));
        return out;
    }
}
