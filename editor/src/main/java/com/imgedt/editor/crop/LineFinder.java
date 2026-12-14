package com.imgedt.editor.crop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Finds straight edges in a gray picture: neighbouring pixels whose brightness
 * changes in the same direction are gathered, and a long thin gathering is a line.
 * A small version of the LSD method of Grompone von Gioi and others.
 */
final class LineFinder {

    private LineFinder() {
    }

    private static final double SAME_DIRECTION = Math.toRadians(22.5);
    private static final int MIN_STRENGTH = 40;

    /** @return lines as x1, y1, x2, y2 in pixels of the picture, longest first */
    static List<double[]> find(int[] gray, int width, int height) {
        int n = width * height;
        int[] soft = blur(gray, width, height);
        float[] strength = new float[n], direction = new float[n];
        int strongest = 0;
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int i = y * width + x;
                int gx = soft[i - width + 1] + 2 * soft[i + 1] + soft[i + width + 1]
                        - soft[i - width - 1] - 2 * soft[i - 1] - soft[i + width - 1];
                int gy = soft[i + width - 1] + 2 * soft[i + width] + soft[i + width + 1]
                        - soft[i - width - 1] - 2 * soft[i - width] - soft[i - width + 1];
                strength[i] = (float) Math.sqrt(gx * gx + gy * gy);
                direction[i] = (float) Math.atan2(gy, gx);
                strongest = Math.max(strongest, (int) strength[i]);
            }
        }
        // Seeds from strongest to weakest, sorted into buckets by strength.
        int[] count = new int[strongest + 2];
        for (int i = 0; i < n; i++) count[strongest - (int) strength[i] + 1]++;
        for (int i = 1; i < count.length; i++) count[i] += count[i - 1];
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[count[strongest - (int) strength[i]]++] = i;

        boolean[] used = new boolean[n];
        int[] region = new int[n];
        double minLength = 0.06 * Math.max(width, height);
        List<double[]> lines = new ArrayList<>();
        for (int seed : order) {
            if (strength[seed] < MIN_STRENGTH) break;
            if (used[seed]) continue;
            used[seed] = true;
            region[0] = seed;
            int size = 1;
            double sumCos = Math.cos(direction[seed]), sumSin = Math.sin(direction[seed]);
            double mean = direction[seed];
            for (int at = 0; at < size; at++) {
                int px = region[at] % width, py = region[at] / width;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int x = px + dx, y = py + dy;
                        if (x < 0 || y < 0 || x >= width || y >= height) continue;
                        int i = y * width + x;
                        if (used[i] || strength[i] < MIN_STRENGTH) continue;
                        double apart = Math.abs(direction[i] - mean);
                        if (apart > Math.PI) apart = 2 * Math.PI - apart;
                        if (apart > SAME_DIRECTION) continue;
                        used[i] = true;
                        region[size++] = i;
                        sumCos += Math.cos(direction[i]);
                        sumSin += Math.sin(direction[i]);
                        mean = Math.atan2(sumSin, sumCos);
                    }
                }
            }
            if (size < minLength) continue;
            double[] line = fit(region, size, width, strength, minLength);
            if (line != null) lines.add(line);
        }
        Collections.sort(lines, (a, b) -> Double.compare(
                Math.hypot(b[2] - b[0], b[3] - b[1]), Math.hypot(a[2] - a[0], a[3] - a[1])));
        return lines;
    }

    /** The line through a gathering of pixels, or null if it is too short or too wide. */
    private static double[] fit(int[] region, int size, int width, float[] strength, double minLength) {
        double cx = 0, cy = 0, total = 0;
        for (int i = 0; i < size; i++) {
            double w = strength[region[i]];
            cx += w * (region[i] % width);
            cy += w * (region[i] / width);
            total += w;
        }
        cx /= total;
        cy /= total;
        double xx = 0, yy = 0, xy = 0;
        for (int i = 0; i < size; i++) {
            double w = strength[region[i]];
            double x = region[i] % width - cx, y = region[i] / width - cy;
            xx += w * x * x;
            yy += w * y * y;
            xy += w * x * y;
        }
        double along = 0.5 * Math.atan2(2 * xy, xx - yy);
        double ux = Math.cos(along), uy = Math.sin(along);
        double from = 0, to = 0, spread = 0;
        for (int i = 0; i < size; i++) {
            double x = region[i] % width - cx, y = region[i] / width - cy;
            double t = x * ux + y * uy, across = -x * uy + y * ux;
            from = Math.min(from, t);
            to = Math.max(to, t);
            spread += strength[region[i]] * across * across;
        }
        double thickness = Math.sqrt(12 * spread / total);
        if (to - from < minLength || to - from < 6 * thickness) return null;
        return new double[]{cx + from * ux, cy + from * uy, cx + to * ux, cy + to * uy};
    }

    private static int[] blur(int[] gray, int width, int height) {
        int[] across = new int[gray.length], out = new int[gray.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                across[i] = gray[x > 0 ? i - 1 : i] + 2 * gray[i] + gray[x < width - 1 ? i + 1 : i];
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                out[i] = (across[y > 0 ? i - width : i] + 2 * across[i]
                        + across[y < height - 1 ? i + width : i]) / 16;
            }
        }
        return out;
    }
}
