package exiles.paths;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** Path finding over small worlds made of text, and the saved ground. */
public final class PathCheck {
    private static final int HEIGHT = 64;
    /** Blocks by place. Everything else is air. */
    private static final class World implements PathFinder.Ground {
        final Map<Long, Integer> blocks = new HashMap<>();
        final Map<Long, GroundChunk> made = new HashMap<>();
        int unknownFrom = Integer.MAX_VALUE;
        static long key(int x, int y, int z) { return (long) (x + 5000) << 40 | (long) (z + 5000) << 16 | y; }
        void set(int x, int y, int z, int block) { blocks.put(key(x, y, z), block); }
        void box(int x1, int y1, int z1, int x2, int y2, int z2, int block) {
            for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) set(x, y, z, block);
        }
        @Override public GroundChunk chunk(int cx, int cz) {
            if (cx >= unknownFrom || cx < -4 || cz < -4 || cz > 8) return null;
            return made.computeIfAbsent((long) cx << 32 | cz & 0xFFFFFFFFL, k -> GroundChunk.scan(new GroundChunk.Blocks() {
                @Override public boolean empty(int section) { return section > 2; }
                @Override public int at(int x, int y, int z) { return blocks.getOrDefault(key(cx * 16 + x, y, cz * 16 + z), GroundChunk.OPEN); }
            }, HEIGHT));
        }
        /** Forgets the chunks that were made before the last change. */
        World fresh() { made.clear(); return this; }
        PathFinder.Result find(int x, int y, int z, int tx, int ty, int tz) { return new PathFinder(this).find(x, y * 2, z, tx, ty * 2, tz); }
        Route route(int x, int y, int z, int tx, int ty, int tz) {
            var finder = new PathFinder(this);
            return Route.of(finder, finder.find(x, y * 2, z, tx, ty * 2, tz), 0);
        }
    }
    private static final int FULL = GroundChunk.solid(0, 2);
    private static World flat() {
        var world = new World();
        world.box(-64, 9, -64, 143, 9, 143, FULL);
        return world;
    }
    private static void check(String what, boolean good) { if (!good) throw new AssertionError(what); }
    private static boolean visits(PathFinder.Result result, int x, int z) {
        for (var s : result.steps()) if (s.x() == x && s.z() == z) return true;
        return false;
    }
    private static PathFinder.Step last(PathFinder.Result r) { return r.steps()[r.steps().length - 1]; }

    public static void main(String[] args) throws Exception {
        var world = flat();
        var way = world.find(0, 10, 0, 40, 10, 25);
        check("arrives on flat ground", way.end() == PathFinder.End.ARRIVES && way.steps().length <= 42);
        var route = world.route(0, 10, 0, 40, 10, 25);
        check("one straight line on flat ground, corners " + route.corners.length, route.corners.length == 2);
        check("follows the player", Math.abs(route.follow(0, 20, 10, 12.5) - route.length() / 2) < 1.5);

        world = flat();
        world.box(20, 10, -40, 20, 12, 40, FULL);
        way = world.find(0, 10, 0, 40, 10, 0);
        check("goes around a high wall", way.end() == PathFinder.End.ARRIVES && (visits(way, 20, 41) || visits(way, 20, -41)));
        route = world.route(0, 10, 0, 40, 10, 0);
        check("smoothed line keeps out of the wall", route.corners.length < 12);
        for (int i = 0; i + 1 < route.x.length; i++) for (double t = 0; t <= 1; t += 0.05) {
            double x = route.x[i] + (route.x[i + 1] - route.x[i]) * t, z = route.z[i] + (route.z[i + 1] - route.z[i]) * t;
            check("line through the wall at " + x + " " + z, !(x > 19.7 && x < 21.3 && z > -40.3 && z < 41.3));
        }
        world.box(20, 10, 7, 20, 11, 7, GroundChunk.OPEN);
        check("uses a door", visits(world.fresh().find(0, 10, 0, 40, 10, 0), 20, 7));

        world = flat();
        world.box(20, 10, -64, 20, 10, 143, GroundChunk.BARRED);
        world.box(20, 11, -64, 20, 11, 143, GroundChunk.OPEN);
        way = world.find(0, 10, 0, 40, 10, 0);
        check("does not climb a fence", way.end() == PathFinder.End.BLOCKED && last(way).x() == 19);

        world = flat();
        for (int i = 0; i < 10; i++) world.box(20 + i, 10, 0, 40, 10 + i, 0, FULL);
        way = world.find(0, 10, 0, 35, 20, 0);
        check("climbs stairs of blocks", way.end() == PathFinder.End.ARRIVES && last(way).height() == 40);
        route = world.route(0, 10, 0, 35, 20, 0);
        check("line rises to the top", route.y[route.y.length - 1] == 20);
        way = world.find(35, 20, 0, 0, 10, 0);
        check("comes down again", way.end() == PathFinder.End.ARRIVES);
        for (int i = 1; i < way.steps().length; i++) check("no harmful fall", way.steps()[i - 1].height() - way.steps()[i].height() <= 6);

        world = flat();
        world.box(20, 10, -64, 60, 13, 143, FULL);
        way = world.find(0, 10, 0, 40, 14, 0);
        check("no way up a cliff", way.end() == PathFinder.End.BLOCKED);
        world.box(19, 10, 30, 19, 13, 30, GroundChunk.CLIMB);
        way = world.fresh().find(0, 10, 0, 40, 14, 0);
        check("uses the ladder", way.end() == PathFinder.End.ARRIVES && visits(way, 19, 30));
        check("climbs down the ladder", world.find(22, 14, 40, 0, 10, 0).end() == PathFinder.End.ARRIVES);

        world = flat();
        world.box(20, 9, -64, 24, 9, 143, GroundChunk.HARM);
        check("does not cross wide lava", world.find(0, 10, 0, 40, 10, 0).end() == PathFinder.End.BLOCKED);
        world.box(20, 9, 50, 24, 9, 50, FULL);
        check("crosses it on the bridge", visits(world.fresh().find(0, 10, 0, 40, 10, 0), 22, 50));

        world = flat();
        world.box(20, 9, -64, 24, 9, 143, GroundChunk.SWIM);
        world.box(20, 8, -64, 24, 8, 143, FULL);
        way = world.find(0, 10, 0, 40, 10, 0);
        check("swims over water", way.end() == PathFinder.End.ARRIVES);
        world.box(20, 9, 6, 24, 9, 6, FULL);
        check("prefers a bridge close by", visits(world.fresh().find(0, 10, 0, 40, 10, 0), 22, 6));

        world = flat();
        world.box(20, 0, -64, 20, 9, 143, GroundChunk.OPEN);
        world.box(20, 0, -64, 20, 0, 143, FULL);
        check("jumps over a gap of one", world.find(0, 10, 0, 40, 10, 0).end() == PathFinder.End.ARRIVES);
        world.box(21, 0, -64, 22, 9, 143, GroundChunk.OPEN);
        check("does not jump over three", world.fresh().find(0, 10, 0, 40, 10, 0).end() == PathFinder.End.BLOCKED);

        world = flat();
        world.box(-64, 12, -64, 143, 12, 143, FULL);
        world.box(0, 11, 0, 60, 11, 0, GroundChunk.solid(1, 2));
        check("a low ceiling blocks only its own columns", !visits(world.find(-5, 10, 0, 65, 10, 0), 30, 0));
        check("stays below the roof", last(world.find(0, 10, 5, 40, 10, 5)).height() == 20);
        check("starts from the roof", world.find(0, 13, 5, 40, 13, 5).steps()[0].height() == 26);

        // Leaves around the player's feet leave no floor there. The next floor straight down is in a cave.
        world = flat();
        world.box(0, 1, 0, 20, 1, 20, FULL);
        world.box(5, 10, 5, 5, 11, 5, FULL);
        way = world.find(5, 10, 5, 40, 10, 5);
        check("starts beside the player, not in the cave below", way.end() == PathFinder.End.ARRIVES && way.steps()[0].height() == 20);
        world = flat();
        world.box(-64, 10, -64, 4, 30, 143, FULL);
        check("starts on the cliff when the player stands on its edge", world.find(5, 31, 5, -30, 31, 5).steps()[0].height() == 62);
        check("starts below the cliff once the player falls", world.find(5, 25, 5, 40, 10, 5).steps()[0].height() == 20);

        world = flat();
        world.unknownFrom = 3;
        way = world.find(0, 10, 0, 100, 10, 0);
        check("leads to the edge of the known ground", way.end() == PathFinder.End.UNKNOWN_AHEAD && last(way).x() == 47);
        check("nothing to start from", new World().find(0, 10, 0, 5, 10, 5) == null);

        // The saved ground gives back the same chunk, and what the player sees now wins over the file.
        var folder = Files.createTempDirectory("eu-ground");
        try {
            var chunk = flat().chunk(0, 0);
            var book = new GroundBook(folder, -64);
            check("new ground", book.put(-3, 5, chunk));
            check("same ground", !book.put(-3, 5, flat().chunk(1, 1)));
            book.save();
            var again = new GroundBook(folder, -64);
            check("read back", chunk.same(again.chunk(-3, 5)) && again.chunk(-3, 6) == null);
            check("another world height is ignored", new GroundBook(folder, 0).chunk(-3, 5) == null);
            var changed = flat();
            changed.set(1, 10, 1, FULL);
            var third = new GroundBook(folder, -64);
            third.put(-3, 5, changed.chunk(0, 0));
            check("newer ground wins", changed.chunk(0, 0).same(third.chunk(-3, 5)));
            third.put(-4, 5, chunk);
            third.save();
            check("saving keeps both", new GroundBook(folder, -64).chunk(-3, 5).same(changed.chunk(0, 0)) && new GroundBook(folder, -64).chunk(-4, 5) != null);
            try (var files = Files.list(folder)) { check("no leftover files", files.allMatch(f -> f.toString().endsWith(".ground"))); }
        } finally {
            try (var files = Files.list(folder)) { for (var f : files.toList()) Files.delete(f); }
            Files.delete(folder);
        }

        long time;
        var frame = new MapLine.Frame(0, 0, 10, 10);
        check("clips a line", java.util.Arrays.equals(MapLine.clip(-10, 5, 20, 5, frame), new double[]{0, 5, 10, 5}));
        check("drops a line outside", MapLine.clip(-10, -5, 20, -5, frame) == null && MapLine.clip(11, 0, 11, 9, frame) == null);
        int[] lines = {0};
        MapLine.draw(new PathGuide.Shape(new double[]{0, 5, 1000}, new double[3], new double[]{0, 5, 5}, 2, -1), (x, y, z) -> new double[]{x, z}, frame, 1, (a, b, c, d, w, color) -> lines[0]++, null);
        check("draws only what fits: " + lines[0], lines[0] > 2 && lines[0] < 10);

        var wide = flat().chunk(0, 0);
        time = System.nanoTime();
        way = new PathFinder((cx, cz) -> cx == 40 && cz == 0 ? new World().chunk(0, 0) : wide).find(0, 20, 0, 648, 20, 8);
        System.out.println("Longest search " + way.end() + " in " + (System.nanoTime() - time) / 1_000_000 + " ms.");

        world = flat();
        var random = new java.util.Random(4);
        for (int i = 0; i < 9000; i++) world.set(random.nextInt(200) - 60, 10, random.nextInt(200) - 60, FULL);
        for (int i = 0; i < 9000; i++) { int x = random.nextInt(200) - 60, z = random.nextInt(200) - 60; world.box(x, 10, z, x, 12, z, FULL); }
        world.box(-1, 10, -1, 1, 13, 1, GroundChunk.OPEN);
        world.find(0, 10, 0, 130, 10, 130);
        time = System.nanoTime();
        way = world.find(0, 10, 0, 130, 10, 130);
        System.out.println("Path checks passed. " + way.end() + " through a maze with " + way.steps().length + " steps in " + (System.nanoTime() - time) / 1000 + " microseconds.");
    }
}
