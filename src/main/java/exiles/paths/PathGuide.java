package exiles.paths;

import exiles.pages.MineBoundsWorld;
import exiles.pins.DestinationGuide;
import exiles.timers.Settings;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** Keeps a walkable way to the current destination up to date. */
public final class PathGuide {
    /** The way that is left, for maps. After the solid points comes the part over ground that nobody has seen yet. */
    record Shape(double[] x, double[] y, double[] z, int solid, int color) {}
    private record Answer(DestinationGuide.Target target, Route route, long time) {}

    /** Work on the game's own thread for each tick, in nanoseconds. */
    private static final long QUICK = 1_000_000, BUSY = 3_000_000;
    private static final int OFF_PATH = 6, SAVE_EVERY = 20 * 60;
    private static ExecutorService worker;
    private static ClientLevel level;
    private static GroundBook book;
    private static final ChunkReader reader = new ChunkReader();
    private static boolean newGround, waiting;
    private static int ticks, askedAt, astray, rest;
    private static double askedX, askedZ;
    private static DestinationGuide.Target target;
    private static volatile Answer answer;
    private static Route route;
    private static double progress, before;
    private static Shape shape;

    private PathGuide() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(PathGuide::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(PathLine::submit);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            leave();
            if (worker == null) return;
            worker.shutdown();
            try { worker.awaitTermination(3, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
    }

    static Route route() { return route; }
    static double progress(float partial) { return before + (progress - before) * partial; }
    static int color() { return target == null ? -1 : target.color(); }
    /** Null when there is nothing to show on a map. */
    static Shape shape() { return Settings.active.enabled(Settings.Feature.PATH_MAP) ? shape : null; }

    private static ExecutorService worker() {
        if (worker == null) worker = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task, "ExileUtilities paths");
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 2);
            return thread;
        });
        return worker;
    }

    private static void leave() {
        if (book != null) worker().execute(book::save);
        level = null;
        book = null;
        reader.start(null);
        clear(null);
    }
    private static void clear(DestinationGuide.Target next) {
        target = next;
        route = null;
        shape = null;
        answer = null;
        progress = before = 0;
        astray = 0;
        askedAt = ticks - 1000;
    }

    private static void tick(Minecraft mc) {
        ticks++;
        boolean wanted = Settings.active.enabled(Settings.Feature.PATH_GROUND) || Settings.active.enabled(Settings.Feature.PATH_MAP);
        if (!wanted || mc.player == null || mc.level == null || !MineBoundsWorld.onServer() || MineBoundsWorld.lobby(mc.level)) {
            if (level != null) leave();
            return;
        }
        if (mc.level != level) {
            if (level != null) leave();
            level = mc.level;
            String place = level.dimension().identifier().toString().replaceAll("[^a-z0-9_.-]", "_");
            book = new GroundBook(FabricLoader.getInstance().getGameDir().resolve("exileutilities/ground").resolve(place), level.getMinY());
            reader.start(level);
        }
        if (ticks % SAVE_EVERY == 0) worker().execute(book::save);

        var next = DestinationGuide.current();
        if (next == null ? target != null : !next.samePlace(target)) clear(next);
        else target = next;
        reader.read(mc, target == null || route != null ? QUICK : BUSY, Integer.MAX_VALUE, PathGuide::readGround);
        if (target == null) return;

        var found = answer;
        if (found != null) {
            answer = null;
            waiting = false;
            // Long searches come less often, so that they never take more than a tenth of one processor core.
            rest = (int) Math.min(600, found.time() / 5_000_000);
            if (found.target().samePlace(target)) use(mc, found.route());
        }
        before = progress;
        if (route != null) {
            progress = route.follow(progress, mc.player.getX(), mc.player.getY(), mc.player.getZ());
            var at = route.place(progress);
            // In the air, only the way over the ground counts.
            boolean off = Math.hypot(at[0] - mc.player.getX(), at[2] - mc.player.getZ()) > OFF_PATH || mc.player.onGround() && Math.abs(at[1] - mc.player.getY()) > 5;
            astray = off ? astray + 1 : 0;
        }
        if (!waiting && due(mc)) ask(mc);
        shape = shape(mc);
    }

    private static void use(Minecraft mc, Route next) {
        route = next;
        progress = before = next == null ? 0 : next.follow(0, mc.player.getX(), mc.player.getY(), mc.player.getZ());
        astray = 0;
        PathLine.reset();
    }

    private static boolean due(Minecraft mc) {
        int since = ticks - askedAt;
        if (since < Math.max(10, rest)) return false;
        if (route == null || astray > 10) return since > 20 || astray > 10 || askedAt < 0;
        if (route.end == PathFinder.End.ARRIVES) return newGround && since > 20;
        boolean moved = Math.hypot(mc.player.getX() - askedX, mc.player.getZ() - askedZ) > 8;
        return since > (route.end == PathFinder.End.UNKNOWN_AHEAD ? 40 : 100) && (moved || newGround);
    }

    private static void ask(Minecraft mc) {
        waiting = true;
        newGround = false;
        astray = 0;
        askedAt = ticks;
        askedX = mc.player.getX();
        askedZ = mc.player.getZ();
        var ground = book;
        var goal = target;
        int x = mc.player.getBlockX(), z = mc.player.getBlockZ(), height = (int) Math.floor((mc.player.getY() - ground.minY()) * 2);
        worker().execute(() -> {
            long start = System.nanoTime();
            Route found = null;
            try {
                var finder = new PathFinder(ground);
                var result = finder.find(x, height, z, goal.x(), (goal.y() - ground.minY()) * 2, goal.z());
                if (result != null && result.steps().length > 1) found = Route.of(finder, result, ground.minY());
            } catch (RuntimeException | OutOfMemoryError e) {
                System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not find a path", e);
            }
            answer = new Answer(goal, found, System.nanoTime() - start);
        });
    }

    private static void readGround(LevelChunk chunk) {
        int cx = chunk.getPos().x(), cz = chunk.getPos().z();
        // A search that runs right now may have read the old ground.
        if (book.put(cx, cz, GroundScan.scan(chunk))) newGround |= waiting || route == null || route.end != PathFinder.End.ARRIVES || route.crosses(Route.chunk(cx, cz));
    }
    private static Shape shape(Minecraft mc) {
        int from = 0, corners = 0;
        if (route != null) {
            corners = route.corners.length;
            while (from < corners && route.along[route.corners[from]] <= progress + 0.5) from++;
        }
        boolean open = route == null || route.end != PathFinder.End.ARRIVES;
        int solid = 1 + corners - from, size = solid + (open ? 1 : 0);
        var x = new double[size];
        var y = new double[size];
        var z = new double[size];
        x[0] = mc.player.getX(); y[0] = mc.player.getY(); z[0] = mc.player.getZ();
        for (int i = 1; i < solid; i++) {
            int at = route.corners[from + i - 1];
            x[i] = route.x[at]; y[i] = route.y[at]; z[i] = route.z[at];
        }
        if (open) { x[solid] = target.x() + 0.5; y[solid] = target.y(); z[solid] = target.z() + 0.5; }
        return new Shape(x, y, z, solid, target.color());
    }
}
