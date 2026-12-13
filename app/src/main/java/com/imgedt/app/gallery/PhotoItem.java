package com.imgedt.app.gallery;

/** One photo in the device's media store. Plain data, no Android types. */
public final class PhotoItem {
    public final long id;
    public final long bucketId;
    public final String bucketName;
    /** Milliseconds since the epoch; newest first in the grid. */
    public final long date;
    /** When the file last changed, in seconds, so a thumbnail is redrawn after an edit. */
    public final long modified;

    public PhotoItem(long id, long bucketId, String bucketName, long date) {
        this(id, bucketId, bucketName, date, 0);
    }

    public PhotoItem(long id, long bucketId, String bucketName, long date, long modified) {
        this.id = id;
        this.bucketId = bucketId;
        this.bucketName = bucketName;
        this.date = date;
        this.modified = modified;
    }

    /** Stable key used by the selection. */
    public String key() {
        return "media:" + id;
    }
}
