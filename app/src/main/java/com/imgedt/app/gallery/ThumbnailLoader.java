package com.imgedt.app.gallery;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads square-ish thumbnails off the UI thread, with a small memory cache.
 * Views are tagged with the URI they want, so recycled grid cells never show
 * a stale picture.
 */
public final class ThumbnailLoader {

    private final ContentResolver resolver;
    private final int sizePx;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache;

    public ThumbnailLoader(ContentResolver resolver, int sizePx) {
        this.resolver = resolver;
        this.sizePx = Math.max(64, sizePx);
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        cache = new LruCache<String, Bitmap>(kb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    public void load(Uri uri, long mediaId, ImageView into) {
        load(uri, mediaId, 0, into);
    }

    /** Like {@link #load(Uri, long, ImageView)}; a new {@code version} skips the cached thumbnail. */
    public void load(Uri uri, long mediaId, long version, ImageView into) {
        final String key = uri.toString() + "#" + version;
        into.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            into.setImageBitmap(cached);
            return;
        }
        into.setImageDrawable(null);
        pool.execute(() -> {
            if (!key.equals(into.getTag())) return; // cell already reused
            Bitmap b = decode(uri, mediaId);
            if (b == null) return;
            cache.put(key, b);
            main.post(() -> {
                if (key.equals(into.getTag())) into.setImageBitmap(b);
            });
        });
    }

    public void shutdown() {
        pool.shutdownNow();
        cache.evictAll();
    }

    @SuppressWarnings("deprecation")
    private Bitmap decode(Uri uri, long mediaId) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return resolver.loadThumbnail(uri, new Size(sizePx, sizePx), null);
            }
            if (mediaId >= 0) {
                Bitmap b = MediaStore.Images.Thumbnails.getThumbnail(resolver, mediaId,
                        MediaStore.Images.Thumbnails.MINI_KIND, null);
                if (b != null) return b;
            }
            return com.imgedt.editor.ImageUtils.decodeBitmapWithOrientation(resolver, uri, sizePx * 2);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

}
