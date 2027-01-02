package com.imgedt.editor.ocr;

/**
 * Evens out a photo before it is read: gray, dark text on a light ground (a dark
 * screen is turned over), the light of shadows and gradients taken out, and the
 * contrast stretched. Plain Java on gray pixels, tested on the computer.
 */
public final class OcrCleanup {

    /** Below this middle brightness the ground is taken to be dark, as on a dark screen. */
    static final int DARK_GROUND = 100;
    /** The share of each block's pixels taken as its ground: text is darker than this. */
    static final float GROUND_PERCENTILE = 0.9f;

    private OcrCleanup() {
    }

    /** Brightness from 0 to 255 of packed ARGB pixels. */
    public static void gray(int[] argb, byte[] out, int offset) {
        for (int i = 0; i < argb.length; i++) {
            int c = argb[i];
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            out[offset + i] = (byte) ((r * 77 + g * 150 + b * 29) >> 8);
        }
    }

    /** Cleans {@code g}, a {@code w} by {@code h} gray picture, in place. */
    public static void clean(byte[] g, int w, int h) {
        if (median(g) < DARK_GROUND) invert(g);
        flatten(g, w, h, blockSize(w, h));
        stretch(g);
    }

    static int blockSize(int w, int h) {
        return Math.max(16, Math.min(256, Math.min(w, h) / 16));
    }

    static int median(byte[] g) {
        int[] hist = histogram(g);
        long half = g.length / 2, seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen > half) return v;
        }
        return 255;
    }

    static void invert(byte[] g) {
        for (int i = 0; i < g.length; i++) g[i] = (byte) (255 - (g[i] & 0xFF));
    }

    /**
     * Divides each pixel by the brightness of the ground around it, so paper in shadow
     * and paper in light both come out white and the text keeps its darkness.
     */
    static void flatten(byte[] g, int w, int h, int block) {
        int gw = (w + block - 1) / block, gh = (h + block - 1) / block;
        float[] ground = new float[gw * gh];
        int[] hist = new int[256];
        for (int by = 0; by < gh; by++) {
            for (int bx = 0; bx < gw; bx++) {
                java.util.Arrays.fill(hist, 0);
                int x0 = bx * block, y0 = by * block;
                int x1 = Math.min(w, x0 + block), y1 = Math.min(h, y0 + block);
                for (int y = y0; y < y1; y++) {
                    int row = y * w;
                    for (int x = x0; x < x1; x++) hist[g[row + x] & 0xFF]++;
                }
                ground[by * gw + bx] = percentile(hist, (x1 - x0) * (y1 - y0), GROUND_PERCENTILE);
            }
        }
        ground = smooth(ground, gw, gh);
        for (int y = 0; y < h; y++) {
            float fy = Math.max(0, Math.min(gh - 1, (y + 0.5f) / block - 0.5f));
            int y0 = (int) fy, y1 = Math.min(gh - 1, y0 + 1);
            float ty = fy - y0;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float fx = Math.max(0, Math.min(gw - 1, (x + 0.5f) / block - 0.5f));
                int x0 = (int) fx, x1 = Math.min(gw - 1, x0 + 1);
                float tx = fx - x0;
                float top = ground[y0 * gw + x0] * (1 - tx) + ground[y0 * gw + x1] * tx;
                float bottom = ground[y1 * gw + x0] * (1 - tx) + ground[y1 * gw + x1] * tx;
                float bg = Math.max(8f, top * (1 - ty) + bottom * ty);
                float v = 255f * (g[row + x] & 0xFF) / bg;
                g[row + x] = (byte) Math.min(255, Math.round(v));
            }
        }
    }

    /** The darkest one percent goes to black and the rest spreads up to white. */
    static void stretch(byte[] g) {
        int[] hist = histogram(g);
        int low = Math.round(percentile(hist, g.length, 0.01f));
        int high = Math.round(percentile(hist, g.length, 0.995f));
        if (high - low < 16) return;
        float k = 255f / (high - low);
        for (int i = 0; i < g.length; i++) {
            int v = Math.round(((g[i] & 0xFF) - low) * k);
            g[i] = (byte) Math.max(0, Math.min(255, v));
        }
    }

    static float percentile(int[] hist, int count, float p) {
        long want = (long) Math.ceil(count * p), seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen >= want) return v;
        }
        return 255;
    }

    private static int[] histogram(byte[] g) {
        int[] hist = new int[256];
        for (byte b : g) hist[b & 0xFF]++;
        return hist;
    }

    /** Each ground value averaged with its neighbours, so block edges don't show. */
    private static float[] smooth(float[] a, int w, int h) {
        float[] out = new float[a.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float sum = 0;
                int n = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                        sum += a[yy * w + xx];
                        n++;
                    }
                }
                out[y * w + x] = sum / n;
            }
        }
        return out;
    }
}
