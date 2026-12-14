package com.imgedt.editor.crop;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks the straightening, vertical and horizontal dials that bring the most line
 * length in a photo upright or level. Lines that don't fit stop counting against a
 * setting once they are a few degrees off, so stray slants don't pull the answer.
 */
final class AutoPerspective {

    private AutoPerspective() {
    }

    private static final double MAX_ROLL = 15, MAX_VERTICAL = 30, MAX_HORIZONTAL = 15;
    private static final double OFF = 3; // degrees after which a line is left out
    private static final int ENOUGH = 3;
    private static final double TRUSTED_HORIZONTAL = 10;

    /**
     * @param lines x1, y1, x2, y2 measured from the middle of the photo
     * @return roll, vertical, horizontal in degrees, or null without enough lines
     */
    static double[] solve(List<double[]> lines, double width, double height) {
        List<double[]> upright = new ArrayList<>(), level = new ArrayList<>();
        for (double[] l : lines) {
            double angle = Math.toDegrees(Math.atan2(Math.abs(l[3] - l[1]), Math.abs(l[2] - l[0])));
            if (angle > 55) upright.add(l);
            else if (angle < 25) level.add(l);
        }
        if (upright.size() < 2 && level.size() < 2) return null;
        double total = 0;
        for (double[] l : upright) total += length(l);
        for (double[] l : level) total += length(l);

        double v = upright.size() >= ENOUGH ? MAX_VERTICAL : 0;
        double h = level.size() >= ENOUGH ? MAX_HORIZONTAL : 0;
        double[] found = search(upright, level, total, width, height, v, h);
        // Lines running away down a street are not meant to be level. Turn the photo
        // sideways only when most level lines agree and it takes no great turn.
        if (found[2] != 0 && (Math.abs(found[2]) > TRUSTED_HORIZONTAL
                || aligned(found, level, width, height) < 0.6)) {
            // Then the level lines don't tell the tilt either, if there are uprights to go by.
            if (upright.size() >= ENOUGH) {
                level = new ArrayList<>();
                total = 0;
                for (double[] l : upright) total += length(l);
            }
            found = search(upright, level, total, width, height, v, 0);
        }
        return found;
    }

    /** The share of the length of these lines that ends up level. */
    private static double aligned(double[] p, List<double[]> level, double width, double height) {
        Homography map = Perspective.levelled(p[0], p[1], p[2], width, height);
        double near = 0, all = 0;
        for (double[] l : level) {
            all += length(l);
            if (miss(map, l, false) < OFF * OFF / 4) near += length(l);
        }
        return near / all;
    }

    private static double[] search(List<double[]> upright, List<double[]> level, double total,
                                   double width, double height, double v, double h) {
        double[] best = {0, 0, 0};
        double cost = cost(best, upright, level, total, width, height);
        for (double roll = -MAX_ROLL; roll <= MAX_ROLL; roll += 1) {
            for (double pitch = -v; pitch <= v; pitch += 2) {
                for (double yaw = -h; yaw <= h; yaw += 2) {
                    double[] at = {roll, pitch, yaw};
                    double c = cost(at, upright, level, total, width, height);
                    if (c < cost) {
                        cost = c;
                        best = at;
                    }
                }
            }
        }
        double[] limit = {MAX_ROLL, v, h};
        for (double step = 0.5; step > 0.04; step /= 2) {
            boolean better = true;
            while (better) {
                better = false;
                for (int i = 0; i < 3; i++) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        double[] at = best.clone();
                        at[i] += sign * step;
                        if (Math.abs(at[i]) > limit[i]) continue;
                        double c = cost(at, upright, level, total, width, height);
                        if (c < cost - 1e-9) {
                            cost = c;
                            best = at;
                            better = true;
                        }
                    }
                }
            }
        }
        return best;
    }

    private static double cost(double[] p, List<double[]> upright, List<double[]> level, double total,
                               double width, double height) {
        Homography map = Perspective.levelled(p[0], p[1], p[2], width, height);
        double sum = 0;
        for (double[] l : upright) sum += miss(map, l, true) * length(l);
        for (double[] l : level) sum += miss(map, l, false) * length(l);
        // A little against large settings, so weak evidence doesn't bend the photo.
        return sum / total + 0.0008 * p[1] * p[1] + 0.002 * p[2] * p[2];
    }

    private static double miss(Homography map, double[] l, boolean upright) {
        double[] a = map.apply(l[0], l[1]), b = map.apply(l[2], l[3]);
        double dx = Math.abs(b[0] - a[0]), dy = Math.abs(b[1] - a[1]);
        double off = Math.toDegrees(upright ? Math.atan2(dx, dy) : Math.atan2(dy, dx));
        return Math.min(off * off, OFF * OFF);
    }

    private static double length(double[] l) {
        return Math.hypot(l[2] - l[0], l[3] - l[1]);
    }
}
