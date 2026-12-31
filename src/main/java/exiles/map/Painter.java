package exiles.map;

/**
 * Paints the terrain, one column of pixels at a time from the near edge to the far one. Whatever is nearer hides what is behind it,
 * so each pixel is painted once and the flat map and the 3D map need the same work.
 */
final class Painter {
    /** Turns 16 bits of colour into a pixel, for a top and for walls towards and away from the light. */
    private static final int[] TOP = new int[65536], LIT = new int[65536], DIM = new int[65536];
    static {
        for (int i = 0; i < 65536; i++) {
            int r = (i >> 11 & 31) * 255 / 31, g = (i >> 5 & 63) * 255 / 63, b = (i & 31) * 255 / 31;
            TOP[i] = pixel(r, g, b);
            LIT[i] = pixel(r * 88 / 100, g * 88 / 100, b * 88 / 100);
            DIM[i] = pixel(r * 62 / 100, g * 62 / 100, b * 66 / 100);
        }
    }

    private Painter() {}
    private static int pixel(int r, int g, int b) { return 0xFF000000 | b << 16 | g << 8 | r; }

    /** Fewer, larger cells when several would share a pixel. */
    static int level(double scale) { return scale >= 0.8 ? 0 : scale >= 0.4 ? 1 : 2; }

    /** Pixels are red, green and blue, from the lowest byte up, and then the area they belong to. */
    static void paint(Terrain terrain, View view, int[] out) {
        int lod = level(view.scale()), width = view.width(), height = view.height(), cell = 1 << lod, bits = 8 - lod, mask = (1 << bits) - 1;
        double sin = Math.sin(view.yaw()), cos = Math.cos(view.yaw()), across = view.scale() * cell, down = across * Math.sin(view.tilt());
        double up = view.scale() * Math.cos(view.tilt());
        if (up < 1e-9) up = 0;
        // The rows of ground that can reach into the picture.
        double near = (height / 2.0 + (terrain.high() - view.base()) * up) / down, far = (-height / 2.0 + (terrain.low() - view.base()) * up) / down;
        double middle = height / 2.0, startX = view.x() / cell, startZ = view.z() / cell;

        // The regions in sight, so that the inner loop needs no lookup.
        double reach = Math.max(Math.abs(near), Math.abs(far)), wide = width / 2.0 / across;
        int fromX = floor(startX - wide * Math.abs(cos) - reach * Math.abs(sin)) - 1 >> bits, toX = floor(startX + wide * Math.abs(cos) + reach * Math.abs(sin)) + 1 >> bits;
        int fromZ = floor(startZ - wide * Math.abs(sin) - reach * Math.abs(cos)) - 1 >> bits, toZ = floor(startZ + wide * Math.abs(sin) + reach * Math.abs(cos)) + 1 >> bits;
        int columns = toX - fromX + 1, rows = toZ - fromZ + 1;
        var sight = new Terrain.Level[columns * rows];
        for (int rz = fromZ; rz <= toZ; rz++) for (int rx = fromX; rx <= toX; rx++) {
            if (!visible(view, rx, rz, terrain.low(), terrain.high())) continue;
            var region = terrain.ready(rx, rz, lod == 0);
            if (region != null) sight[(rz - fromZ) * columns + rx - fromX] = region.levels[lod];
        }

        java.util.Arrays.fill(out, 0, width * height, World.OUTSIDE);
        // Moving away from the viewer.
        double dx = -sin, dz = -cos, everyX = Math.abs(dx) < 1e-9 ? 1e18 : 1 / Math.abs(dx), everyZ = Math.abs(dz) < 1e-9 ? 1e18 : 1 / Math.abs(dz);
        int stepX = dx > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        int[] wallX = stepX > 0 ? LIT : DIM, wallZ = stepZ > 0 ? LIT : DIM;
        double length = near - far, foot = 26 * up;
        boolean layers = up >= 3;
        for (int px = 0; px < width; px++) {
            double u = (px + 0.5 - width / 2.0) / across;
            double x = startX + u * cos + near * sin, z = startZ - u * sin + near * cos;
            int ix = floor(x), iz = floor(z);
            double nextX = everyX > 1e17 ? 1e18 : (stepX > 0 ? ix + 1 - x : x - ix) * everyX, nextZ = everyZ > 1e17 ? 1e18 : (stepZ > 0 ? iz + 1 - z : z - iz) * everyZ;
            double at = 0;
            int filled = height, regionX = Integer.MIN_VALUE, regionZ = 0;
            Terrain.Level level = null;
            boolean gap = true;
            int[] wall = wallX;
            while (at < length) {
                if (ix >> bits != regionX || iz >> bits != regionZ) {
                    regionX = ix >> bits;
                    regionZ = iz >> bits;
                    int column = regionX - fromX, row = regionZ - fromZ;
                    level = column < 0 || row < 0 || column >= columns || row >= rows ? null : sight[row * columns + column];
                }
                double next = Math.min(nextX, nextZ);
                int spot = (iz & mask) << bits | ix & mask, area = 0, h = level == null ? Terrain.NONE : level.height[spot];
                if (h == Terrain.NONE) gap = true;
                else {
                    double lift = (h - view.base()) * up, edge = middle + (near - at) * down - lift, back = middle + (near - next) * down - lift;
                    area = Areas.at(ix << lod, iz << lod) << 24;
                    int top = Math.max(0, ceil(edge - 0.5));
                    if (top < filled) {
                        // At the edge of what is known, the ground ends in a cliff.
                        int bottom = gap ? Math.min(filled, Math.max(top, (int) (edge + foot))) : filled;
                        int color = wall[level.wall[spot] & 0xFFFF] & 0xFFFFFF | area;
                        if (layers) for (int y = top; y < bottom; y++) out[y * width + px] = (floor((y + 0.5 - edge) / up) & 1) == 0 ? color : darker(color);
                        else for (int y = top; y < bottom; y++) out[y * width + px] = color;
                        filled = top;
                    }
                    top = Math.max(0, ceil(back - 0.5));
                    if (top < filled) {
                        int color = TOP[level.top[spot] & 0xFFFF] & 0xFFFFFF | area;
                        for (int y = top; y < filled; y++) out[y * width + px] = color;
                        filled = top;
                    }
                    gap = false;
                    if (filled <= 0) break;
                }
                at = next;
                if (nextX < nextZ) { ix += stepX; nextX += everyX; wall = wallX; }
                else { iz += stepZ; nextZ += everyZ; wall = wallZ; }
            }
        }
    }
    private static int darker(int color) { return color & 0xFF000000 | (color & 0xFFFFFF) - ((color & 0xF0F0F0) >> 4); }

    private static boolean visible(View view, int rx, int rz, int low, int high) {
        double left = 1e18, right = -1e18, top = 1e18, bottom = -1e18;
        for (int i = 0; i < 4; i++) {
            double x = (rx + (i & 1)) * 256.0, z = (rz + (i >> 1)) * 256.0, l = view.left(x, z);
            left = Math.min(left, l);
            right = Math.max(right, l);
            top = Math.min(top, view.top(x, high, z));
            bottom = Math.max(bottom, view.top(x, low, z));
        }
        return right >= 0 && left <= view.width() && bottom >= 0 && top <= view.height();
    }
    private static int floor(double v) { int i = (int) v; return i > v ? i - 1 : i; }
    private static int ceil(double v) { int i = (int) v; return i < v ? i + 1 : i; }
}
