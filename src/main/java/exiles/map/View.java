package exiles.map;

/**
 * How the map looks at the world: straight down, or tilted for a view in 3D. Lines stay parallel, so moving the map only shifts the picture.
 * The scale is in pixels for each block and the angles are in radians. A tilt of a quarter turn looks straight down.
 * The base is the height that stays in place when the tilt changes.
 */
record View(double x, double z, double scale, double yaw, double tilt, double base, int width, int height) {
    static final double FLAT = Math.PI / 2, TILTED = Math.toRadians(38);
    /** How the map in 3D looks at the world at first, and how far it can be tilted. The hidden blocks that the mod leaves out are hidden only in between. */
    static final double ASIDE = -Math.PI / 4, LOWEST = Math.toRadians(25), STEEPEST = Math.toRadians(80);

    /** Across the picture, from its left edge. */
    double left(double wx, double wz) { return width / 2.0 + ((wx - x) * Math.cos(yaw) - (wz - z) * Math.sin(yaw)) * scale; }
    /** Down the picture, from its top edge. */
    double top(double wx, double wy, double wz) {
        return height / 2.0 + ((wx - x) * Math.sin(yaw) + (wz - z) * Math.cos(yaw)) * scale * Math.sin(tilt) - (wy - base) * scale * Math.cos(tilt);
    }
    /** The x and z of a pixel for ground at this height. */
    double[] ground(double left, double top, double wy) {
        double across = (left - width / 2.0) / scale, down = ((top - height / 2.0) / scale + (wy - base) * Math.cos(tilt)) / Math.sin(tilt);
        return new double[]{x + across * Math.cos(yaw) + down * Math.sin(yaw), z - across * Math.sin(yaw) + down * Math.cos(yaw)};
    }
    /** Whether a picture of the other view only has to be moved or stretched to show this one. */
    boolean sameAngle(View other) { return other != null && Math.abs(yaw - other.yaw) < 1e-6 && Math.abs(tilt - other.tilt) < 1e-6; }

    View at(double x, double z) { return new View(x, z, scale, yaw, tilt, base, width, height); }
    View scaled(double scale) { return new View(x, z, scale, yaw, tilt, base, width, height); }
    View turned(double yaw, double tilt) { return new View(x, z, scale, yaw, tilt, base, width, height); }
    /** A larger or smaller picture around the same middle. */
    View sized(int width, int height) { return new View(x, z, scale, yaw, tilt, base, width, height); }
    /** Moved by less than a pixel, so that pictures with the same scale and angle have their pixels in the same places. */
    View aligned() {
        double across = left(0, 0), down = top(0, 0, 0);
        var to = ground(width / 2.0 + across - Math.rint(across), height / 2.0 + down - Math.rint(down), base);
        return at(to[0], to[1]);
    }
    /** Zooms so that the place under this pixel stays there. */
    View zoomed(double scale, double left, double top) {
        var before = ground(left, top, base);
        var next = scaled(scale);
        var after = next.ground(left, top, base);
        return next.at(x + before[0] - after[0], z + before[1] - after[1]);
    }
}
