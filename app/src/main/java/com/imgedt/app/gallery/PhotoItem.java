package com.imgedt.app.gallery;

/** One photo in the device's media store. Plain data, no Android types. */
public final class PhotoItem {
    public final long id;
    /** The directory the file is in, relative to shared storage, such as "DCIM/Camera/". */
    public final String dir;
    /** Milliseconds since the epoch: when it was taken, else when it arrived. */
    public final long date;
    /** When the file last changed, in seconds, so a thumbnail is redrawn after an edit. */
    public final long modified;

    public PhotoItem(long id, String dir, long date, long modified) {
        this.id = id;
        this.dir = dir == null ? "" : dir;
        this.date = date;
        this.modified = modified;
    }
}
