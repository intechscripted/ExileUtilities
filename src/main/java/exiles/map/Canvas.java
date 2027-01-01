package exiles.map;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A picture of the map that is painted in the background. The previous one stays on the screen until the next is ready. */
final class Canvas {
    /** How good a picture is. From above there is only one kind. In 3D, it is a quick sketch, or has one ray for each pixel, or has smooth edges as well. */
    private static final int FLAT = 0, SKETCH = 1, PLAIN = 2, FINE = 3;

    /** The aim is the view that was asked for. A sketch of it has fewer pixels. */
    private record Painted(View view, View aim, Terrain terrain, int version, int grade, ByteBuffer pixels, double[] range) {}
    private volatile Painted done;
    private boolean busy, unwanted;
    private volatile boolean stop;
    private final BooleanSupplier halt = () -> stop;
    private Picture picture = new Picture();
    /** With layers, the picture before this one. It was drawn from another side, so it shows what is hidden in this one. */
    private Picture older = new Picture();
    private View olderView;
    private double[] olderRange;
    private final Artist artist = new Artist();
    /** What the picture on the screen shows, or null before the first one. */
    private View view;
    private Terrain terrain;
    private int version, grade;
    /** When the picture has layers, the greatest and the lowest height in it. */
    private double[] range;
    private long askedAt, waitUntil;
    /** In 3D: what should be on the screen, what the picture on the screen was made for, and what is painted now. */
    private View goal, reached, aim;
    private int making, fashion;
    // Used by the painting thread only while busy.
    private int[] colors = {};
    private ByteBuffer pixels = ByteBuffer.allocate(0);

    View view() { return view; }

    /** The map from above. Call in every frame. Land that changed is painted at most a few times a second. */
    void want(Terrain of, View next) {
        take();
        goal = reached = null;
        long now = System.nanoTime();
        if (busy) { stop = true; return; }
        if (next.width() < 1 || next.height() < 1 || now < waitUntil || next.equals(view) && of == terrain && (of.version() == version || now - askedAt < 250_000_000L)) return;
        askedAt = now;
        start(next, next, of, FLAT, out -> {
            of.merge();
            Painter.paint(of, next, out);
            return true;
        });
    }
    /**
     * The map in 3D. Call in every frame. The picture reaches further than the view by the margin, so that moving only shifts it.
     * While the map turns, each picture is a sketch. Once it stands still, it gets sharp, and then nothing is left to do.
     */
    void follow(Terrain of, View next, boolean turning, int margin, int threads) {
        take();
        if (next.width() < 1 || next.height() < 1 || System.nanoTime() < waitUntil) return;
        Artist.dress();
        if (fashion != Artist.fashion()) { fashion = Artist.fashion(); goal = reached = null; }
        int width = next.width() + 2 * margin, height = next.height() + 2 * margin;
        if (turning) goal = null;
        else if (goal == null || !goal.sameAngle(next) || goal.scale() != next.scale() || goal.width() != width || goal.height() != height
                || Math.abs(next.left(goal.x(), goal.z()) - next.width() / 2.0) > margin * 0.5 || Math.abs(next.top(goal.x(), goal.base(), goal.z()) - next.height() / 2.0) > margin * 0.5)
            goal = next.sized(width, height).aligned();
        if (busy) {
            // A sketch is ready in a moment, and so is the edge of a map that only moved. Anything else is given up when it is not needed any more.
            if (making > SKETCH && !aim.equals(goal) && (making == FINE && threads > 1 || goal == null || aim.scale() != goal.scale() || !aim.sameAngle(goal))) stop = true;
            return;
        }
        if (goal == null) { if (!next.equals(reached)) sketch(of, next, threads, 24, 2, 1); return; }
        if (goal.equals(reached) && grade == FINE) return;
        // There is no hurry with the edges, so half of the threads do them.
        if (threads == 1 || goal.equals(reached) && grade == PLAIN) paint(of, FINE, (threads + 1) / 2);
        else if (goal.equals(reached) || view != null && grade != FLAT && view.sameAngle(goal) && goal.scale() / view.scale() < 2.6 && covers(next) || artist.effort(goal, threads) < 45) paint(of, PLAIN, threads);
        else sketch(of, goal, threads, 40, 2, 1);
    }
    /** Only a sketch, as good as it gets in this many milliseconds. It knows how high everything is, so it can still be turned. Call in every frame while it is needed. */
    void rough(Terrain of, View next, int threads, double time, float leaves) {
        take();
        if (busy || next.width() < 1 || next.height() < 1 || System.nanoTime() < waitUntil || next.equals(reached)) return;
        var small = small(next, threads, time, 1.25);
        var range = new double[2];
        start(small, next, of, SKETCH, 3, range, out -> Artist.layers(small, threads, leaves, out, halt, range));
    }
    boolean busy() { return busy; }
    /** Forgets the picture, but keeps its memory. */
    void clear() {
        stop = true;
        unwanted = busy;
        view = olderView = goal = reached = null;
    }
    private void paint(Terrain of, int how, int threads) {
        var next = goal;
        start(next, next, of, how, out -> artist.paint(next, how == FINE, threads, out, halt));
        // For the player's marker and for clicks beside a cliff.
        Surveyor.worker().execute(() -> { of.exact(next); of.trim(); });
    }
    private void sketch(Terrain of, View full, int threads, double time, double least, float leaves) {
        var small = small(full, threads, time, least);
        start(small, full, of, SKETCH, out -> Artist.sketch(small, threads, leaves, out, halt));
    }
    private static View small(View full, int threads, double time, double least) {
        double part = Math.max(least, Artist.coarseness(full.width(), full.height(), threads, time));
        return new View(full.x(), full.z(), full.scale() / part, full.yaw(), full.tilt(), full.base(), (int) (full.width() / part) + 2, (int) (full.height() / part) + 2);
    }
    /** Whether the picture on the screen reaches over the whole of this view. */
    boolean covers(View next) {
        if (view == null || !view.sameAngle(next) || next.scale() / view.scale() > 9) return false;
        double ratio = next.scale() / view.scale(), w = view.width() * ratio / 2, h = view.height() * ratio / 2, x = next.left(view.x(), view.z()), y = next.top(view.x(), view.base(), view.z());
        return x - w <= 2 && y - h <= 2 && x + w >= next.width() - 2 && y + h >= next.height() - 2;
    }
    private void start(View next, View aim, Terrain of, int how, Predicate<int[]> work) { start(next, aim, of, how, 1, null, work); }
    private void start(View next, View aim, Terrain of, int how, int layers, double[] range, Predicate<int[]> work) {
        busy = true;
        stop = unwanted = false;
        making = how;
        this.aim = aim;
        Surveyor.worker().execute(() -> {
            var result = new Painted(null, null, of, 0, how, null, null);
            try {
                int size = next.width() * next.height() * layers;
                if (colors.length < size) { colors = new int[size]; pixels = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()); }
                if (work.test(colors)) {
                    pixels.clear();
                    pixels.asIntBuffer().put(colors, 0, size);
                    result = new Painted(next, aim, of, of.version(), how, pixels.limit(size * 4), range);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not paint the map", e);
                result = new Painted(null, null, of, -1, how, null, null);
            }
            done = result;
            if (how == FLAT) of.trim();
        });
    }
    void take() {
        var next = done;
        if (next == null) return;
        done = null;
        busy = false;
        if (unwanted) { unwanted = false; return; }
        if (next.view == null) {
            // After a failure, it does not try again in every frame.
            if (next.version < 0) waitUntil = System.nanoTime() + 2_000_000_000L;
            return;
        }
        if (next.range != null) {
            olderView = range == null ? null : view;
            olderRange = range;
            var before = picture;
            picture = older;
            older = before;
        }
        picture.put(next.pixels, next.view.width(), next.view.height() * (next.range == null ? 1 : 3));
        view = next.view;
        range = next.range;
        reached = next.aim;
        grade = next.grade;
        terrain = next.terrain;
        version = next.version;
    }
    void close() {
        stop = true;
        picture.close();
        older.close();
        view = olderView = goal = reached = null;
    }

    /** One pixel of the screen shows this many pixels of the picture. */
    void draw(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double fromX, double fromY, double step) {
        draw(g, left, top, right, bottom, fromX, fromY, fromX + (right - left) * step, fromY + (bottom - top) * step);
    }
    /** Draws a part of the picture. The part is in pixels of the picture and may reach over its edge. A sketch is stretched softly. */
    void draw(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double fromX, double fromY, double toX, double toY) {
        draw(g, left, top, right, bottom, fromX, fromY, toX, toY, Shade.EVEN);
    }
    /** The same with one area that stands out. */
    void draw(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double fromX, double fromY, double toX, double toY, int color) {
        if (view != null) picture.map(g, new org.joml.Matrix3x2f(g.pose()), left, top, right, bottom, fromX, fromY, toX, toY, grade != FLAT && Math.abs((toX - fromX) / (right - left) - 1) > 0.002, color);
    }
    /** The same turned around one of its pixels. */
    void spin(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double cx, double cy, double homeX, double homeY, double step, double yaw) {
        if (view != null) picture.spin(g, left, top, right, bottom, cx, cy, homeX, homeY, step, yaw);
    }
    /** The rough picture as this camera sees it. Everything in it moves as its height says, so nothing leans over while the map turns. */
    void turned(GuiGraphicsExtractor g, View camera, int color) {
        if (view == null || range == null) return;
        double far = apart(view, camera), other = olderView == null ? 9 : apart(olderView, camera);
        if (far < 0.002 || other > 0.5 || Math.abs(olderView.scale() / view.scale() - 1) > 0.5) turned(g, picture, view, range, camera, color, false);
        else if (other < far) {
            turned(g, picture, view, range, camera, color, false);
            turned(g, older, olderView, olderRange, camera, color, true);
        } else {
            turned(g, older, olderView, olderRange, camera, color, false);
            turned(g, picture, view, range, camera, color, true);
        }
    }
    /** How far one has to turn from one view to the other. */
    private static double apart(View a, View b) { return Math.hypot(Math.IEEEremainder(a.yaw() - b.yaw(), 2 * Math.PI), a.tilt() - b.tilt()); }
    /** With gaps, it leaves out what the picture does not know, so that another one can show it. */
    private static void turned(GuiGraphicsExtractor g, Picture picture, View view, double[] range, View camera, int color, boolean gaps) {
        double w = view.width(), h = view.height();
        // Where the corners of the screen are in the picture, for things at the greatest height: left top, left bottom, right bottom and right top.
        var corners = new float[8];
        for (int i = 0; i < 4; i++) {
            var at = spot(view, camera, i < 2 ? 0 : camera.width(), i == 0 || i == 3 ? 0 : camera.height(), range[0]);
            corners[i * 2] = (float) (at[0] / w);
            corners[i * 2 + 1] = (float) (at[1] / h);
        }
        var high = spot(view, camera, 0, 0, range[0]);
        var low = spot(view, camera, 0, 0, range[1]);
        picture.turned(g, camera.width(), camera.height(), corners, (low[0] - high[0]) / w, (low[1] - high[1]) / h, Shade.gaps(color, gaps));
    }
    /** Where the picture shows what this pixel of the camera shows, if that is at this height. */
    private static double[] spot(View view, View camera, double left, double top, double height) {
        var at = camera.ground(left, top, height);
        return new double[]{view.left(at[0], at[1]), view.top(at[0], height, at[1])};
    }
}
