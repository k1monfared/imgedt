package com.imgedt.app.gallery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The gallery seen as folders. The top folder holds the camera's photos loose and one
 * tile for every other folder. Pictures and DCIM are where photos live, not tiles
 * themselves. A tile sits among the photos by the date of its newest one.
 */
public final class Folder {

    private static final String CAMERA = "DCIM/Camera/";

    /** "" for the top, else the folder names joined by "/". */
    public final String key;
    public final String name;
    /** The photos directly in this folder, newest first. */
    private final List<PhotoItem> photos = new ArrayList<>();
    private final Map<String, Folder> folders = new LinkedHashMap<>();
    private PhotoItem cover;
    private int count;

    private Folder(String key, String name) {
        this.key = key;
        this.name = name;
    }

    /** @param newestFirst every photo, newest first */
    public static Folder tree(List<PhotoItem> newestFirst) {
        Folder top = new Folder("", "");
        for (PhotoItem p : newestFirst) {
            Folder at = top;
            at.hold(p);
            for (String part : parts(p.dir)) {
                Folder child = at.folders.get(part);
                if (child == null) {
                    child = new Folder(at.key.isEmpty() ? part : at.key + "/" + part, part);
                    at.folders.put(part, child);
                }
                at = child;
                at.hold(p);
            }
            at.photos.add(p);
        }
        return top;
    }

    /** The tiles a photo's directory, such as "Pictures/Trips/", sits under. */
    static List<String> parts(String dir) {
        List<String> parts = new ArrayList<>();
        for (String part : dir.split("/")) {
            if (!part.isEmpty()) parts.add(part);
        }
        if (parts.isEmpty()) return parts;
        // Other apps keep photos deep under Android/: their last name says what they are.
        if (parts.get(0).equals("Android")) return Collections.singletonList(parts.get(parts.size() - 1));
        boolean dcim = parts.get(0).equals("DCIM");
        if (dcim || parts.get(0).equals("Pictures")) parts.remove(0);
        // Camera apps use DCIM/Camera or numbered folders like DCIM/100ANDRO.
        if (dcim && !parts.isEmpty() && (parts.get(0).equals("Camera") || parts.get(0).matches("\\d{3}\\w*"))) {
            parts.remove(0);
        }
        return parts;
    }

    /**
     * Where photos can be moved, as label to directory: the camera, and every directory
     * under Pictures and DCIM that holds photos. Android lets photos live nowhere else.
     */
    public static Map<String, String> destinations(List<PhotoItem> photos) {
        Set<String> dirs = new TreeSet<>();
        for (PhotoItem p : photos) {
            if (p.dir.startsWith("Pictures/") || p.dir.startsWith("DCIM/")) dirs.add(p.dir);
        }
        dirs.add(CAMERA);
        Map<String, Integer> uses = new HashMap<>();
        for (String dir : dirs) {
            Integer n = uses.get(label(dir));
            uses.put(label(dir), n == null ? 1 : n + 1);
        }
        Map<String, String> out = new TreeMap<>();
        for (String dir : dirs) {
            String label = label(dir);
            // Two folders with one name: say which by its whole path.
            out.put(uses.get(label) > 1 ? dir.substring(0, dir.length() - 1) : label, dir);
        }
        return out;
    }

    private static String label(String dir) {
        if (dir.equals(CAMERA)) return "Camera";
        List<String> parts = parts(dir);
        if (!parts.isEmpty()) {
            StringBuilder out = new StringBuilder(parts.get(0));
            for (int i = 1; i < parts.size(); i++) out.append(" / ").append(parts.get(i));
            return out.toString();
        }
        String[] path = dir.split("/");
        return path[path.length - 1];
    }

    private void hold(PhotoItem p) {
        if (cover == null) cover = p;
        count++;
    }

    /** The newest photo in the folder or below it. */
    public PhotoItem cover() {
        return cover;
    }

    public long newest() {
        return cover == null ? 0 : cover.date;
    }

    /** How many photos the folder holds, subfolders included. */
    public int count() {
        return count;
    }

    /** The folder with this key below this one, this one for "", or null. */
    public Folder find(String wanted) {
        Folder at = this;
        if (wanted.isEmpty()) return at;
        for (String part : wanted.split("/")) {
            at = at.folders.get(part);
            if (at == null) return null;
        }
        return at;
    }

    /** What the grid shows: {@link PhotoItem}s and {@link Folder}s together, newest first. */
    public List<Object> items() {
        List<Object> out = new ArrayList<>(photos);
        out.addAll(folders.values());
        Collections.sort(out, (a, b) -> Long.compare(dateOf(b), dateOf(a)));
        return out;
    }

    /** Every photo in the folder and below it. */
    public List<PhotoItem> all() {
        List<PhotoItem> out = new ArrayList<>(photos);
        for (Folder child : folders.values()) out.addAll(child.all());
        Collections.sort(out, (a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    /**
     * Every folder that holds photos itself, side by side, newest first. Each shows only
     * its own photos.
     *
     * @param loose the name for the photos that sit at the top, the camera's
     */
    public List<Folder> albums(String loose) {
        List<Folder> out = new ArrayList<>();
        addAlbums(out, loose);
        Collections.sort(out, (a, b) -> Long.compare(b.newest(), a.newest()));
        return out;
    }

    private void addAlbums(List<Folder> out, String loose) {
        if (!photos.isEmpty()) {
            // "*" keeps the top one's key apart from "", which means no album is open.
            Folder album = new Folder("*" + key, key.isEmpty() ? loose : key.replace("/", " / "));
            for (PhotoItem p : photos) {
                album.hold(p);
                album.photos.add(p);
            }
            out.add(album);
        }
        for (Folder child : folders.values()) child.addAlbums(out, loose);
    }

    private static long dateOf(Object item) {
        return item instanceof Folder ? ((Folder) item).newest() : ((PhotoItem) item).date;
    }
}
