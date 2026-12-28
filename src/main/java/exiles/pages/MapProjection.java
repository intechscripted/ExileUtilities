package exiles.pages;

/** MineBounds worldmap camera and terrain bounds. Output is in millionths of the pin layer. */
final class MapProjection {
    private static final double DIAGONAL = Math.sqrt(0.5);
    private static final double SLOPE = DIAGONAL * Math.sin(Math.toRadians(35));
    private static final double HEIGHT = 0.55 * Math.cos(Math.toRadians(35));

    static String position(double x, double y, double z) {
        // The public terrain raster covers 1624 by 1420 cells of two blocks each.
        if (!(x >= -1824 && x < 1424 && z >= -1136 && z < 1704 && Double.isFinite(y))) return "hide";
        double u = ((x + z) * DIAGONAL + 1980) / 4097;
        double v = ((z - x) * SLOPE - y * HEIGHT + 1094) / 2231;
        if (u < 0 || u > 1 || v < 0 || v > 1) return "hide";
        return "self:" + Math.round(u * 1000000) + "," + Math.round(v * 1000000);
    }
}
