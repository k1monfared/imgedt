package com.imgedt.editor.crop;

import android.graphics.Matrix;

/**
 * A perspective transform of the plane, as a 3 by 3 matrix in rows. Never changed
 * after it is made.
 */
final class Homography {

    private final double[] m;

    private Homography(double... m) {
        this.m = m;
    }

    static Homography identity() {
        return new Homography(1, 0, 0, 0, 1, 0, 0, 0, 1);
    }

    static Homography of(double... rows) {
        return new Homography(rows.clone());
    }

    static Homography translate(double x, double y) {
        return new Homography(1, 0, x, 0, 1, y, 0, 0, 1);
    }

    static Homography scale(double x, double y) {
        return new Homography(x, 0, 0, 0, y, 0, 0, 0, 1);
    }

    static Homography rotate(double degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return new Homography(c, -s, 0, s, c, 0, 0, 0, 1);
    }

    /** This transform, followed by {@code next}. */
    Homography then(Homography next) {
        double[] r = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) r[3 * i + j] += next.m[3 * i + k] * m[3 * k + j];
            }
        }
        return new Homography(r);
    }

    /** The bottom row applied to a point. Zero on the horizon, where points run off. */
    double depth(double x, double y) {
        return m[6] * x + m[7] * y + m[8];
    }

    /** Where a point goes: x, y. */
    double[] apply(double x, double y) {
        double w = depth(x, y);
        return new double[]{(m[0] * x + m[1] * y + m[2]) / w, (m[3] * x + m[4] * y + m[5]) / w};
    }

    Homography inverse() {
        double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        return new Homography(
                (e * i - f * h) / det, (c * h - b * i) / det, (b * f - c * e) / det,
                (f * g - d * i) / det, (a * i - c * g) / det, (c * d - a * f) / det,
                (d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det);
    }

    boolean isIdentity() {
        double[] one = identity().m;
        for (int i = 0; i < 9; i++) {
            if (Math.abs(m[i] / m[8] - one[i]) > 1e-9) return false;
        }
        return true;
    }

    /** The transform taking four points (x, y pairs) onto four others. */
    static Homography quadToQuad(double[] from, double[] to) {
        double[][] a = new double[8][9];
        for (int k = 0; k < 4; k++) {
            double x = from[2 * k], y = from[2 * k + 1], u = to[2 * k], v = to[2 * k + 1];
            a[2 * k] = new double[]{x, y, 1, 0, 0, 0, -u * x, -u * y, u};
            a[2 * k + 1] = new double[]{0, 0, 0, x, y, 1, -v * x, -v * y, v};
        }
        for (int col = 0; col < 8; col++) {
            int pivot = col;
            for (int row = col + 1; row < 8; row++) {
                if (Math.abs(a[row][col]) > Math.abs(a[pivot][col])) pivot = row;
            }
            double[] swap = a[col];
            a[col] = a[pivot];
            a[pivot] = swap;
            for (int row = 0; row < 8; row++) {
                if (row == col) continue;
                double factor = a[row][col] / a[col][col];
                for (int j = col; j < 9; j++) a[row][j] -= factor * a[col][j];
            }
        }
        double[] r = new double[9];
        for (int i = 0; i < 8; i++) r[i] = a[i][8] / a[i][i];
        r[8] = 1;
        return new Homography(r);
    }

    /** The same transform for drawing. */
    Matrix toMatrix() {
        float[] values = new float[9];
        for (int i = 0; i < 9; i++) values[i] = (float) (m[i] / m[8]);
        Matrix out = new Matrix();
        out.setValues(values);
        return out;
    }
}
