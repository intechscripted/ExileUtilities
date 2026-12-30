package exiles.paths;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import static exiles.paths.GroundChunk.*;

/** A found way as a line that follows the ground, in world coordinates. */
final class Route {
    /** The line of the ground, with two points wherever the height changes. */
    final double[] x, y, z;
    /** The length of the line from the start to each point. */
    final double[] along;
    final boolean[] water;
    /** The corners, for maps. They index the points above. */
    final int[] corners;
    final PathFinder.End end;
    private final LongOpenHashSet chunks = new LongOpenHashSet();

    private Route(double[] x, double[] y, double[] z, boolean[] water, int[] corners, PathFinder.End end) {
        this.x = x; this.y = y; this.z = z; this.water = water; this.corners = corners; this.end = end;
        along = new double[x.length];
        for (int i = 1; i < x.length; i++) along[i] = along[i - 1] + Math.sqrt((x[i] - x[i - 1]) * (x[i] - x[i - 1]) + (y[i] - y[i - 1]) * (y[i] - y[i - 1]) + (z[i] - z[i - 1]) * (z[i] - z[i - 1]));
    }
    static long chunk(int cx, int cz) { return (long) cx << 32 | cz & 0xFFFFFFFFL; }
    /** Whether the way goes through this chunk. */
    boolean crosses(long chunk) { return chunks.contains(chunk); }
    double length() { return along.length == 0 ? 0 : along[along.length - 1]; }

    /** The last point at or before this distance. */
    int at(double distance) {
        int i = Arrays.binarySearch(along, distance);
        return i >= 0 ? i : Math.max(0, -i - 2);
    }

    /** The distance along the way of the place nearest to a player who was at the given distance before. */
    double follow(double before, double px, double py, double pz) {
        double best = Double.MAX_VALUE, found = before;
        for (int i = at(Math.max(0, before - 12)); i + 1 < x.length && along[i] <= before + 40; i++) {
            double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], size = dx * dx + dz * dz;
            double t = size < 1e-9 ? 0 : Math.clamp(((px - x[i]) * dx + (pz - z[i]) * dz) / size, 0, 1);
            double ox = x[i] + dx * t - px, oy = (y[i] + (y[i + 1] - y[i]) * t - py) * 0.5, oz = z[i] + dz * t - pz, off = ox * ox + oy * oy + oz * oz;
            if (off < best - 1e-6) { best = off; found = along[i] + (along[i + 1] - along[i]) * t; }
        }
        return found;
    }
    double[] place(double distance) {
        int i = at(distance);
        if (i + 1 >= x.length) return new double[]{x[i], y[i], z[i]};
        double size = along[i + 1] - along[i], t = size < 1e-9 ? 0 : (distance - along[i]) / size;
        return new double[]{x[i] + (x[i + 1] - x[i]) * t, y[i] + (y[i + 1] - y[i]) * t, z[i] + (z[i + 1] - z[i]) * t};
    }

    /** Pulls the steps from block to block into straight lines wherever nothing is in the way. */
    static Route of(PathFinder finder, PathFinder.Result result, int minY) {
        var draw = new Drawing(finder, minY);
        var steps = result.steps();
        draw.point(steps[0].x() + 0.5, steps[0].height(), steps[0].z() + 0.5, steps[0].water());
        draw.corner();
        for (int i = 0; i < steps.length - 1; ) {
            int next = i + 1;
            for (int reach = Math.min(steps.length - 1, i + 48); reach > next; reach -= Math.max(1, (reach - i) / 8))
                if (draw.clear(steps[i], steps[reach])) { next = reach; break; }
            draw.line(steps[i], steps[next], next > i + 1);
            draw.corner();
            i = next;
        }
        var route = new Route(draw.trim(draw.x), draw.trim(draw.y), draw.trim(draw.z), Arrays.copyOf(draw.water, draw.count), Arrays.copyOf(draw.corners, draw.turns), result.end());
        for (var step : steps) route.chunks.add(chunk(step.x() >> 4, step.z() >> 4));
        return route;
    }

    private static final class Drawing {
        /** Keeps the shoulders of the player clear of walls. */
        private static final double SHOULDER = 0.35;
        final PathFinder finder;
        final int minY;
        double[] x = new double[256], y = new double[256], z = new double[256];
        boolean[] water = new boolean[256];
        int[] corners = new int[64];
        int count, turns;

        Drawing(PathFinder finder, int minY) { this.finder = finder; this.minY = minY; }
        double[] trim(double[] values) { return Arrays.copyOf(values, count); }

        void point(double px, double height, double pz, boolean wet) {
            if (count == x.length) {
                x = Arrays.copyOf(x, count * 2); y = Arrays.copyOf(y, count * 2); z = Arrays.copyOf(z, count * 2);
                water = Arrays.copyOf(water, count * 2);
            }
            x[count] = px; y[count] = minY + height / 2; z[count] = pz; water[count++] = wet;
        }
        void corner() {
            if (turns == corners.length) corners = Arrays.copyOf(corners, turns * 2);
            corners[turns++] = count - 1;
        }

        boolean clear(PathFinder.Step a, PathFinder.Step b) {
            if (a.water() != b.water()) return false;
            double dx = b.x() - a.x(), dz = b.z() - a.z(), size = Math.hypot(dx, dz), sx = -dz / size * SHOULDER, sz = dx / size * SHOULDER;
            return walk(a, b, 0, 0, false) && walk(a, b, sx, sz, false) && walk(a, b, -sx, -sz, false);
        }
        void line(PathFinder.Step a, PathFinder.Step b, boolean straight) {
            if (straight) walk(a, b, 0, 0, true);
            else if (a.height() != b.height() || a.water() != b.water()) {
                // One step: change the height where the two columns meet, on the side of the lower one.
                boolean gap = Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z()) > 1 && (a.x() == b.x() || a.z() == b.z());
                edge(a, b, gap ? 0.75 : 0.5, a.height(), b.height(), a.water(), b.water());
            }
            point(b.x() + 0.5, b.height(), b.z() + 0.5, b.water());
        }
        private void edge(PathFinder.Step a, PathFinder.Step b, double t, int before, int after, boolean wetBefore, boolean wetAfter) {
            double dx = b.x() - a.x(), dz = b.z() - a.z();
            t += (after > before ? -0.08 : 0.08) / Math.hypot(dx, dz);
            point(a.x() + 0.5 + dx * t, before, a.z() + 0.5 + dz * t, wetBefore);
            point(a.x() + 0.5 + dx * t, after, a.z() + 0.5 + dz * t, wetAfter);
        }

        /** Goes straight from one step to the other over gentle ground, moved sideways a little. */
        private boolean walk(PathFinder.Step a, PathFinder.Step b, double sideX, double sideZ, boolean draw) {
            double fx = a.x() + 0.5 + sideX, fz = a.z() + 0.5 + sideZ, dx = b.x() - a.x(), dz = b.z() - a.z();
            int cx = (int) Math.floor(fx), cz = (int) Math.floor(fz), ex = (int) Math.floor(fx + dx), ez = (int) Math.floor(fz + dz);
            int stepX = dx > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
            double everyX = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx), everyZ = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
            double nextX = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? cx + 1 - fx : fx - cx) * everyX;
            double nextZ = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? cz + 1 - fz : fz - cz) * everyZ;
            int here = spot(cx, cz, a.height(), a.water());
            if (here == NONE) return false;
            while (cx != ex || cz != ez) {
                double t;
                if (Math.abs(nextX - nextZ) < 1e-9) {
                    // Exactly over a corner: both columns beside it must be open.
                    if (step(here, cx + stepX, cz) == NONE || step(here, cx, cz + stepZ) == NONE) return false;
                    t = nextX; cx += stepX; cz += stepZ; nextX += everyX; nextZ += everyZ;
                } else if (nextX < nextZ) { t = nextX; cx += stepX; nextX += everyX; }
                else { t = nextZ; cz += stepZ; nextZ += everyZ; }
                if (t > 1 + 1e-9) return false;
                int next = step(here, cx, cz);
                if (next == NONE) return false;
                if (draw && floor(next) != floor(here)) edge(a, b, t, floor(here), floor(next), a.water(), b.water());
                here = next;
            }
            return Math.abs(floor(here) - b.height()) <= 1;
        }
        /** No place to stand has its floor at the limit. */
        private static final int NONE = LIMIT;
        private int spot(int px, int pz, int height, boolean wet) {
            var chunk = finder.chunkAt(px, pz);
            if (chunk == null) return NONE;
            for (int i = chunk.first(px, pz); i < chunk.end(px, pz); i++)
                if (Math.abs(floor(chunk.spot(i)) - height) <= 1 && water(chunk.spot(i)) == wet) return chunk.spot(i);
            return NONE;
        }
        private int step(int from, int px, int pz) {
            var chunk = finder.chunkAt(px, pz);
            if (chunk == null) return NONE;
            int best = NONE, off = 3;
            for (int i = chunk.first(px, pz); i < chunk.end(px, pz); i++) {
                int next = chunk.spot(i), up = Math.abs(floor(next) - floor(from));
                if (up < off && water(next) == water(from) && PathFinder.move(from, next) >= 0) { off = up; best = next; }
            }
            return best;
        }
    }
}
