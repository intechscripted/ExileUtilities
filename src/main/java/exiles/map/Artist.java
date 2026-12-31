package exiles.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Draws the map in 3D from the blocks of the world, at any zoom and from any side. The graphics card has no part in it.
 * It uses a few threads that give way to the game. What is drawn stays, so moving the map only draws the part that is new.
 */
final class Artist {
    static final int SIDE = 128;
    /** At most this many threads draw, and never more than a part of what the computer has. */
    static final int HELPERS = Math.clamp(Runtime.getRuntime().availableProcessors() * 3 / 8, 1, 10);
    private static final Scene scene = new Scene();
    private static volatile Looks looks;
    private static volatile int fashion;
    private static ExecutorService helpers;
    /** How many rays one thread follows in a millisecond. It is measured all the time. */
    private static volatile double speed = 900, quick = 900;

    /** A square of the picture. The middle of the world is in the corner of the square 0, 0. */
    private record Key(double scale, double yaw, double tilt, int x, int y) {}
    private record Part(int[] pixels, boolean smooth) {}

    private static final int[] EMPTY = {};

    /** The squares that were used last. */
    private final LinkedHashMap<Key, Part> parts = new LinkedHashMap<>(256, 0.75F, true);
    private int worn;

    static Scene scene() { return scene; }
    /** The models and textures in use. Call it on the render thread before anything is drawn. */
    static void dress() { if (looks == null) looks = new Looks(net.minecraft.client.Minecraft.getInstance()); }
    /** The game loaded other textures. */
    static void undress() { looks = null; fashion++; }
    /** Goes up when everything looks different. */
    static int fashion() { return fashion; }

    private static synchronized ExecutorService helpers() {
        if (helpers == null) helpers = Executors.newFixedThreadPool(HELPERS, task -> {
            var thread = new Thread(task, "ExileUtilities map drawing");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        return helpers;
    }
    /** Each thread keeps its tracer, which remembers a lot. */
    private record Hand(Looks looks, Tracer tracer) {}
    private static final ThreadLocal<Hand> hands = new ThreadLocal<>();
    private static Tracer tracer(Looks now, float leaves, BooleanSupplier stop) {
        var hand = hands.get();
        if (hand == null || hand.looks != now) hands.set(hand = new Hand(now, new Tracer(scene, now::of, now.water, stop)));
        return hand.tracer.with(leaves, stop);
    }
    /** Does this on one of the threads when it has time. Without textures or after it was stopped, it gets no tracer. */
    static void later(float leaves, BooleanSupplier stop, Consumer<Tracer> work) {
        helpers().execute(() -> { var now = looks; work.accept(now == null || stop.getAsBoolean() ? null : tracer(now, leaves, stop)); });
    }

    /** Each thread keeps its carver and its molder as well. */
    record Tool(Looks looks, Skins skins, Carver carver, Molder molder) {}
    private static final ThreadLocal<Tool> tools = new ThreadLocal<>();
    /** Does this on one of the threads when it has time. Without textures, it gets nothing to work with. */
    static void carve(Skins skins, Consumer<Tool> work) {
        helpers().execute(() -> {
            var now = looks;
            var tool = tools.get();
            if (now != null && (tool == null || tool.looks != now || tool.skins != skins)) tools.set(tool = new Tool(now, skins, new Carver(scene, now, skins), new Molder(scene, now)));
            work.accept(now == null ? null : tool);
            scene.trim();
        });
    }

    /** Works through the list on some threads. Returns false when it was stopped. */
    private static <T> boolean all(List<T> list, int threads, double rays, float leaves, BooleanSupplier stop, Function<Tracer, Consumer<T>> work) {
        var now = looks;
        if (now == null) return false;
        if (list.isEmpty()) return !stop.getAsBoolean();
        var queue = new ConcurrentLinkedQueue<>(list);
        long since = System.nanoTime();
        var running = new ArrayList<Future<?>>();
        int count = Math.min(threads, list.size());
        for (int i = 0; i < count; i++) running.add(helpers().submit(() -> {
            var draw = work.apply(tracer(now, leaves, stop));
            for (T next; !stop.getAsBoolean() && (next = queue.poll()) != null; ) draw.accept(next);
        }));
        try { for (var one : running) one.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        catch (ExecutionException e) { throw new IllegalStateException(e.getCause()); }
        if (stop.getAsBoolean()) return false;
        double measured = rays / count / Math.max(0.2, (System.nanoTime() - since) / 1e6);
        if (rays > 20_000) speed = Math.clamp(speed * 0.6 + measured * 0.4, 50, 20_000);
        return true;
    }

    /** How many pixels in both directions share one ray, so that a picture is ready in about this many milliseconds. */
    static double coarseness(int width, int height, int threads, double time) { return Math.clamp(Math.sqrt((double) width * height / (quick * threads * time)), 1, threads > 4 ? 3 : 5); }
    /** A small picture, quickly. */
    static boolean sketch(View view, int threads, float leaves, int[] out, BooleanSupplier stop) {
        return sketch(view, threads, leaves, stop, tracer -> y -> tracer.paint(view, 0, y, view.width(), Math.min(ROWS, view.height() - y), out, y * view.width(), view.width()));
    }
    /** The same as three pictures that can still be turned a little. The range becomes the greatest and the lowest height in it, and the depths are from one to the other. */
    static boolean layers(View view, int threads, float leaves, int[] out, BooleanSupplier stop, double[] range) {
        if (!sketch(view, threads, leaves, stop, tracer -> y -> tracer.layers(view, y, Math.min(ROWS, view.height() - y), out))) return false;
        int plane = view.width() * view.height(), low = 65535, high = 0;
        for (int i = 2 * plane; i < 3 * plane; i++) {
            int land = out[i] & 65535, veil = out[i] >>> 16;
            if (land < 65535) { low = Math.min(low, land); high = Math.max(high, land); }
            if (veil < 65535) low = Math.min(low, veil);
        }
        if (high <= low) high = low + 1;
        float part = 65535F / (high - low);
        for (int i = 2 * plane; i < 3 * plane; i++) out[i] = Math.min(65535, (int) (((out[i] >>> 16) - low) * part)) << 16 | Math.min(65535, (int) (((out[i] & 65535) - low) * part));
        range[0] = 320 - low * 384 / 65535.0;
        range[1] = 320 - high * 384 / 65535.0;
        return true;
    }
    private static final int ROWS = 24;
    private static boolean sketch(View view, int threads, float leaves, BooleanSupplier stop, Function<Tracer, Consumer<Integer>> work) {
        long since = System.nanoTime();
        var list = new ArrayList<Integer>();
        for (int y = 0; y < view.height(); y += ROWS) list.add(y);
        if (!all(list, threads, (double) view.width() * view.height(), leaves, stop, work)) return false;
        // The mean of the times, not of the speeds, so that it gets careful quickly after a slow one. Land that had to be read first does not count for much.
        double now = (double) view.width() * view.height() / threads / Math.max(0.2, (System.nanoTime() - since) / 1e6);
        quick = Math.clamp(2 / (1 / quick + 1 / Math.max(now, quick / 3)), 100, 5_000);
        return true;
    }


    private static Key key(View v, int x, int y) { return new Key(v.scale(), v.yaw(), v.tilt(), x, y); }
    /** The squares of this view that are not drawn yet, or not smooth yet, those in the middle first. */
    private List<Key> missing(View view, boolean smooth) {
        if (worn != fashion) { worn = fashion; parts.clear(); }
        int left = -(int) Math.round(view.left(0, 0)), top = -(int) Math.round(view.top(0, 0, 0));
        var list = new ArrayList<Key>();
        for (int y = Math.floorDiv(top, SIDE); y * SIDE < top + view.height(); y++) for (int x = Math.floorDiv(left, SIDE); x * SIDE < left + view.width(); x++) {
            var part = parts.get(key(view, x, y));
            if (part == null || smooth && !part.smooth) list.add(key(view, x, y));
        }
        double midX = (left + view.width() / 2.0) / SIDE - 0.5, midY = (top + view.height() / 2.0) / SIDE - 0.5;
        list.sort(Comparator.comparingDouble(k -> Math.hypot(k.x - midX, k.y - midY)));
        return list;
    }
    /** About how many milliseconds it takes to draw the rest of this view. */
    double effort(View view, int threads) { return missing(view, false).size() * (double) SIDE * SIDE / (speed * threads); }

    /** Draws what is missing, with one ray for each pixel or with smooth edges. The view has to be aligned. Returns false when it was stopped, but keeps what is done. */
    boolean paint(View view, boolean smooth, int threads, int[] out, BooleanSupplier stop) {
        var origin = new View(0, 0, view.scale(), view.yaw(), view.tilt(), 0, 0, 0);
        var done = new ConcurrentLinkedQueue<Map.Entry<Key, Part>>();
        var list = new ArrayList<Map.Entry<Key, int[]>>();
        for (var key : missing(view, smooth)) { var part = parts.get(key); list.add(Map.entry(key, part == null ? EMPTY : part.pixels)); }
        // Smoothing follows about one more ray for each pixel.
        boolean whole = all(list, threads, (double) list.size() * SIDE * SIDE, 1, stop, tracer -> next -> {
            var key = next.getKey();
            var plain = next.getValue();
            int left = key.x * SIDE, top = key.y * SIDE;
            if (plain == EMPTY) tracer.paint(origin, left, top, SIDE, SIDE, plain = new int[SIDE * SIDE], 0, SIDE);
            var pixels = plain;
            if (smooth && !stop.getAsBoolean()) tracer.smooth(origin, left, top, SIDE, plain, pixels = new int[SIDE * SIDE]);
            if (!stop.getAsBoolean()) done.add(Map.entry(key, new Part(pixels, smooth)));
        });
        for (var e : done) parts.put(e.getKey(), e.getValue());
        if (!whole) return false;
        int left = -(int) Math.round(view.left(0, 0)), top = -(int) Math.round(view.top(0, 0, 0)), width = view.width(), height = view.height(), count = 0;
        for (int y = Math.floorDiv(top, SIDE); y * SIDE < top + height; y++) for (int x = Math.floorDiv(left, SIDE); x * SIDE < left + width; x++) {
            count++;
            var pixels = parts.get(key(view, x, y)).pixels;
            int fromX = Math.max(left, x * SIDE), toX = Math.min(left + width, (x + 1) * SIDE), fromY = Math.max(top, y * SIDE), toY = Math.min(top + height, (y + 1) * SIDE);
            for (int row = fromY; row < toY; row++) System.arraycopy(pixels, (row - y * SIDE) * SIDE + fromX - x * SIDE, out, (row - top) * width + fromX - left, toX - fromX);
        }
        // The last zoom and a little more, for those who go back.
        for (var i = parts.entrySet().iterator(); parts.size() > count * 2 + 16 && i.hasNext(); ) { i.next(); i.remove(); }
        return true;
    }
}
