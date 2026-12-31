package exiles.paths;

/** The way on a flat map: a line where the ground is known, then dashes straight to the destination. */
public final class MapLine {
    /** Where a place in the world is on the screen, or null when it cannot be shown. */
    @FunctionalInterface public interface Placer { double[] at(double x, double y, double z); }
    @FunctionalInterface public interface Brush { void line(double x1, double y1, double x2, double y2, double width, int color); }
    /** The part of the screen that belongs to the map. */
    public record Frame(double left, double top, double right, double bottom) {}

    private static final int EDGE = 0xFF0A1418;

    private MapLine() {}
    public static boolean hidden() { return PathGuide.shape() == null; }

    public static void draw(Placer placer, Frame frame, double width, Brush brush) { draw(placer, frame, width, brush, null); }
    /** With the place on the screen where the map shows the player, or null. */
    public static void draw(Placer placer, Frame frame, double width, Brush brush, double[] start) {
        var shape = PathGuide.shape();
        if (shape != null) draw(shape, placer, frame, width, brush, start);
    }

    static void draw(PathGuide.Shape shape, Placer placer, Frame frame, double width, Brush brush, double[] start) {
        int size = shape.x().length;
        var at = new double[size][];
        for (int i = 0; i < size; i++) at[i] = i == 0 && start != null ? start : placer.at(shape.x()[i], shape.y()[i], shape.z()[i]);
        for (int pass = 0; pass < 2; pass++) {
            double wide = pass == 0 ? width * 1.9 : width;
            int color = pass == 0 ? EDGE : shape.color();
            double[] from = at[0];
            for (int i = 1; i < size; i++) {
                double[] to = at[i];
                if (from == null || to == null) { from = to; continue; }
                boolean dashed = i >= shape.solid();
                // Zoomed out, many corners fall on the same spot.
                if (!dashed && i + 1 < shape.solid() && Math.hypot(to[0] - from[0], to[1] - from[1]) < width * 0.7) continue;
                var part = clip(from[0], from[1], to[0], to[1], frame);
                if (part != null) {
                    if (dashed) dashes(from, to, part, width, wide, color, brush);
                    else brush.line(part[0], part[1], part[2], part[3], wide, color);
                }
                from = to;
            }
        }
    }

    private static void dashes(double[] from, double[] to, double[] part, double width, double wide, int color, Brush brush) {
        double length = Math.hypot(to[0] - from[0], to[1] - from[1]);
        if (length < 1e-6) return;
        double dx = (to[0] - from[0]) / length, dz = (to[1] - from[1]) / length, every = width * 5, dash = width * 2;
        double start = (part[0] - from[0]) * dx + (part[1] - from[1]) * dz, end = (part[2] - from[0]) * dx + (part[3] - from[1]) * dz;
        // Count from the beginning, so that the dashes do not swim when the map moves.
        for (double d = Math.floor(start / every) * every; d < end; d += every) {
            double a = Math.max(d, start), b = Math.min(d + dash, end);
            if (b > a) brush.line(from[0] + dx * a, from[1] + dz * a, from[0] + dx * b, from[1] + dz * b, wide, color);
        }
    }

    /** The part of a line inside of the frame, or null. */
    static double[] clip(double x1, double y1, double x2, double y2, Frame frame) {
        if (frame == null) return new double[]{x1, y1, x2, y2};
        double from = 0, to = 1, dx = x2 - x1, dy = y2 - y1;
        double[][] sides = {{-dx, x1 - frame.left}, {dx, frame.right - x1}, {-dy, y1 - frame.top}, {dy, frame.bottom - y1}};
        for (var side : sides) {
            if (side[0] == 0) { if (side[1] < 0) return null; continue; }
            double t = side[1] / side[0];
            if (side[0] < 0) from = Math.max(from, t); else to = Math.min(to, t);
        }
        return from >= to ? null : new double[]{x1 + dx * from, y1 + dy * from, x1 + dx * to, y1 + dy * to};
    }
}
