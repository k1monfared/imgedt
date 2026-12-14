package com.imgedt.editor.crop;

/**
 * The perspective corrections, all in pixels measured from the middle of the photo.
 */
final class Perspective {

    private Perspective() {
    }

    /** Focal length assumed for a photo, as a share of its diagonal: a phone's main camera or so. */
    private static final double FOCAL = 0.8;

    /**
     * The three perspective dials, each in degrees. Vertical and horizontal turn the
     * photo as a camera would see it turned: above zero, vertical widens the top and
     * horizontal widens the right. Shear slides the bottom sideways against the top.
     * The middle of the photo stays put and keeps its size.
     */
    static Homography sliders(double vertical, double horizontal, double shear, double width, double height) {
        if (vertical == 0 && horizontal == 0 && shear == 0) return Homography.identity();
        double f = FOCAL * Math.hypot(width, height);
        // One turn of the camera for both dials, about an axis lying in the photo, so
        // that a quarter turn of the photo swaps the two exactly.
        double a = Math.toRadians(vertical), b = Math.toRadians(horizontal);
        double angle = Math.hypot(a, b);
        double x = angle == 0 ? 0 : a / angle, y = angle == 0 ? 0 : b / angle;
        double cos = Math.cos(angle), sin = Math.sin(angle), rest = 1 - cos;
        Homography turned = Homography.of(
                1 - rest * y * y, rest * x * y, f * sin * y,
                rest * x * y, 1 - rest * x * x, -f * sin * x,
                -sin * y / f, sin * x / f, cos);
        double[] middle = turned.apply(0, 0);
        turned = turned.then(Homography.translate(-middle[0], -middle[1]));
        // Measured evenly on both sides, so a mirrored photo comes out exactly mirrored.
        double step = 0.001;
        double[] l = turned.apply(-step, 0), r = turned.apply(step, 0);
        double[] u = turned.apply(0, -step), d = turned.apply(0, step);
        double area = ((r[0] - l[0]) * (d[1] - u[1]) - (r[1] - l[1]) * (d[0] - u[0])) / (4 * step * step);
        double size = 1 / Math.sqrt(Math.abs(area));
        return turned.then(Homography.scale(size, size))
                .then(Homography.of(1, Math.tan(Math.toRadians(shear)), 0, 0, 1, 0, 0, 0, 1));
    }

    /** The vertical and horizontal dials followed by a straightening turn. */
    static Homography levelled(double roll, double vertical, double horizontal, double width, double height) {
        return sliders(vertical, horizontal, 0, width, height).then(Homography.rotate(roll));
    }

    /**
     * Width over height of the rectangle in the real world that appears as this
     * four-cornered shape (top left, top right, bottom right, bottom left, measured
     * from the middle of a photo of the given size). After Zhang and He,
     * "Whiteboard scanning and image enhancement".
     */
    static double shape(double[] q, double width, double height) {
        double[] m1 = {q[0], q[1], 1}, m2 = {q[2], q[3], 1}, m3 = {q[6], q[7], 1}, m4 = {q[4], q[5], 1};
        double k2 = dot(cross(m1, m4), m3) / dot(cross(m2, m4), m3);
        double k3 = dot(cross(m1, m4), m2) / dot(cross(m3, m4), m2);
        double[] n2 = {k2 * m2[0] - m1[0], k2 * m2[1] - m1[1], k2 - 1};
        double[] n3 = {k3 * m3[0] - m1[0], k3 * m3[1] - m1[1], k3 - 1};
        double diagonal = Math.hypot(width, height);
        double f2 = -(n2[0] * n3[0] + n2[1] * n3[1]) / (n2[2] * n3[2]);
        // With a pair of sides parallel, or nearly, the focal length can't be read off.
        double low = 0.35 * diagonal, high = 4 * diagonal;
        if (!(f2 > low * low && f2 < high * high)) f2 = FOCAL * FOCAL * diagonal * diagonal;
        double ratio = Math.sqrt((n2[0] * n2[0] + n2[1] * n2[1] + n2[2] * n2[2] * f2)
                / (n3[0] * n3[0] + n3[1] * n3[1] + n3[2] * n3[2] * f2));
        double plain = plainShape(q);
        // Far from what the sides measure means the corners are too rough to trust.
        return ratio > plain / 3 && ratio < plain * 3 ? ratio : plain;
    }

    /** Width over height from the lengths of the sides alone. */
    private static double plainShape(double[] q) {
        return (side(q, 0, 1) + side(q, 3, 2)) / (side(q, 0, 3) + side(q, 1, 2));
    }

    private static double side(double[] q, int a, int b) {
        return Math.hypot(q[2 * a] - q[2 * b], q[2 * a + 1] - q[2 * b + 1]);
    }

    /** A four-cornered shape made into an upright rectangle around the middle. */
    static final class Flat {
        final Homography map;
        final double width, height;

        Flat(Homography map, double width, double height) {
            this.map = map;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * @param camera true when the points are on the photo as the camera took it, so
     *               its real shape can be worked out
     */
    static Flat flatten(double[] quad, double photoWidth, double photoHeight, boolean camera) {
        double ratio = camera ? shape(quad, photoWidth, photoHeight) : plainShape(quad);
        double w = Math.max(side(quad, 0, 1), side(quad, 3, 2));
        double h = Math.max(side(quad, 0, 3), side(quad, 1, 2));
        // Keep the longer side as it is and work the other out, so no detail is lost.
        if (w / h > ratio) h = w / ratio;
        else w = h * ratio;
        double[] to = {-w / 2, -h / 2, w / 2, -h / 2, w / 2, h / 2, -w / 2, h / 2};
        return new Flat(Homography.quadToQuad(quad, to), w, h);
    }

    /** True when the corners go clockwise round a shape with no dents or crossed sides. */
    static boolean isConvex(double[] q) {
        for (int i = 0; i < 4; i++) {
            int a = i, b = (i + 1) % 4, c = (i + 2) % 4;
            double turn = (q[2 * b] - q[2 * a]) * (q[2 * c + 1] - q[2 * b + 1])
                    - (q[2 * b + 1] - q[2 * a + 1]) * (q[2 * c] - q[2 * b]);
            if (turn <= 0) return false;
        }
        return true;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }
}
