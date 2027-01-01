package exiles.map;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

/**
 * The large map in 3D. Relief renders one static world model from the current camera, even when it stops moving.
 * CPU-rendered squares are only a fallback when the graphics card cannot render the model.
 * Use it on the render thread only.
 */
final class Mosaic {
    private static final int SIDE = Artist.SIDE, ACROSS = 8, SHEET = SIDE * ACROSS, UPLOADS = 32;

    /** Squares that belong together. The middle of the world is in the corner of the square 0, 0. */
    private record Level(double scale, double yaw, double tilt, float leaves) {
        View origin() { return new View(0, 0, scale, yaw, tilt, 0, 0, 0); }
        boolean angle(View view) { return Math.abs(yaw - view.yaw()) < 1e-6 && Math.abs(tilt - view.tilt()) < 1e-6; }
    }
    private record Spot(Level level, int x, int y) {}
    /** Where a square is on the graphics card. The pixels are kept until its edges are smooth. */
    private static final class Square {
        final int place;
        boolean smooth;
        int[] plain;
        long used;
        Square(int place) { this.place = place; }
    }
    private record Sheet(GpuTexture texture, GpuTextureView view) {}
    /** Without pixels, the square was given up. */
    private record Done(Spot spot, int[] pixels, boolean smooth, boolean failed) {}
    /** The squares of a level that a view needs. */
    private record Area(int left, int top, int right, int bottom) {
        static Area of(View view, double around, double ahead, double down) {
            double x = -view.left(0, 0), y = -view.top(0, 0, 0), w = view.width(), h = view.height();
            return new Area(Math.floorDiv((int) Math.floor(x - w * around + Math.min(0, ahead)), SIDE), Math.floorDiv((int) Math.floor(y - h * around + Math.min(0, down)), SIDE),
                    Math.floorDiv((int) Math.ceil(x + w * (1 + around) + Math.max(0, ahead)), SIDE), Math.floorDiv((int) Math.ceil(y + h * (1 + around) + Math.max(0, down)), SIDE));
        }
        int count() { return (right - left + 1) * (bottom - top + 1); }
    }

    private final Map<Spot, Square> squares = new HashMap<>();
    private final Set<Spot> making = new HashSet<>();
    private final List<Sheet> sheets = new ArrayList<>();
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private final ByteBuffer upload = ByteBuffer.allocateDirect(SIDE * SIDE * 4).order(ByteOrder.nativeOrder());
    /** The last levels, the newest first. */
    private final ArrayList<Level> levels = new ArrayList<>();
    /** A quick picture with fewer pixels, for places that have no square yet and while the map turns. */
    private final Canvas rough = new Canvas();
    /** The primary renderer: the blocks themselves, projected with depth from the current view. */
    private final Relief relief = new Relief();
    private boolean solid;
    private float veil;
    private volatile int epoch;
    private Level goal;
    private boolean turning, settled;
    private long frame, waitUntil;
    private int fashion;
    private View exact, last;
    private View lastCamera;
    private long movedAt;
    private volatile boolean exacting;
    private double speedX, speedY;
    /** How many squares in view are not there yet, and how many of them have no other sharp square in their place. */
    private int missing, bare;

    private boolean whole(View view) {
        var area = Area.of(view, 0, 0, 0);
        for (int y = area.top; y <= area.bottom; y++) for (int x = area.left; x <= area.right; x++) if (!squares.containsKey(new Spot(goal, x, y))) return false;
        return true;
    }

    /** Call in every frame, with the view on the screen and the one where the movement ends. */
    void follow(Terrain land, View now, View next, boolean turns, boolean held, float leaves, float nextLeaves) {
        Artist.dress();
        frame++;
        if (fashion != Artist.fashion()) { fashion = Artist.fashion(); empty(); }
        if (next.width() < 1 || next.height() < 1) { solid = false; return; }
        boolean wasSolid = solid;
        long time = System.nanoTime();
        if (!now.equals(lastCamera)) { lastCamera = now; movedAt = time; }
        boolean idle = !turns && now.equals(next) && time - movedAt >= 250_000_000L;
        veil = leaves;
        // Geometry prefetch is independent of the CPU fallback's tile queue. It keeps land around
        // the current camera ready to draw before the next drag or rotation starts. Only do optional
        // prefetch after actual camera movement stops (dragging updates both pose and goal).
        solid = relief.want(now, next, Artist.HELPERS, idle, leaves);
        if (solid) {
            if (!wasSolid) {
                // Stop outstanding CPU tile/rough work so it cannot compete with the geometry jobs.
                give();
                goal = null;
                settled = false;
                rough.clear();
            }
            // Completed pixels from the previously stopped CPU tasks are no longer visible.
            // Do not spend GPU transfer time or allocate more textures for them.
            for (Done nextTile; (nextTile = done.poll()) != null;) making.remove(nextTile.spot);
            rough.take();
            turning = turns;
            if (idle) exact(land, next);
            return;
        }
        if (wasSolid) { turning = false; last = null; }
        // Building GPU geometry is the normal startup path, not a reason to start a
        // second incompatible CPU renderer that fights for the same worker threads.
        if (!relief.unsupported()) return;
        take();
        if (System.nanoTime() < waitUntil) return;
        // CPU pictures still use a small number of cache keys, but that never quantizes the model.
        float fallbackLeaves = (float) (1 - 0.84 * Math.round((1 - (turns ? leaves : nextLeaves)) / 0.84 * 16) / 16);
        if (turns) {
            if (!turning) {
                turning = true;
                // The picture that was made ready for this is still good when it shows the same land. It was drawn from another angle by now.
                var ready = rough.view();
                if (ready != null && !rough.covers(now.turned(ready.yaw(), ready.tilt()))) rough.clear();
                give();
                goal = null;
                ahead = now;
                aheadSince = System.nanoTime();
                turnYaw = turnTilt = 0;
            }
            settled = false;
            last = null;
            // A little larger than the screen and a little ahead, because the map turns on while this is drawn.
            var soon = ahead(now);
            rough.rough(land, larger(soon), Artist.HELPERS, time(), fallbackLeaves);
            last = null;
            return;
        }
        turning = false;
        var level = new Level(next.scale(), next.yaw(), next.tilt(), fallbackLeaves);
        if (!level.equals(goal)) {
            give();
            goal = level;
            levels.remove(level);
            levels.addFirst(level);
            while (levels.size() > 12) levels.removeLast();
        }
        pace(now);
        work(land, next, held);
        if (idle) exact(land, next);
    }
    private static View larger(View view) { return view.sized((int) (view.width() * 1.12), (int) (view.height() * 1.12)); }
    /** Where the map turned from lately, and how fast it turns, for each second. */
    private View ahead;
    private long aheadSince;
    private double turnYaw, turnTilt;
    /** How many milliseconds one picture may take. The slower the map turns, the longer a picture is of use, and the sharper it can be. */
    private double time() {
        double pace = Math.hypot(turnYaw, turnTilt);
        return pace < 0.05 ? 60 : Math.clamp(125 - 45 * pace, 55, 110);
    }
    private View ahead(View now) {
        long time = System.nanoTime();
        double passed = (time - aheadSince) / 1e9;
        if (passed > 0.03) {
            turnYaw = Math.IEEEremainder(now.yaw() - ahead.yaw(), 2 * Math.PI) / passed;
            turnTilt = (now.tilt() - ahead.tilt()) / passed;
            ahead = now;
            aheadSince = time;
        }
        // The map is between this picture and the one before while it is shown, so together they show almost everything.
        double part = (time() + 22) / 1000;
        return turnYaw == 0 && turnTilt == 0 ? now : now.turned(now.yaw() + Math.clamp(turnYaw * part, -0.15, 0.15), Math.clamp(now.tilt() + Math.clamp(turnTilt * part, -0.1, 0.1), Math.min(View.LOWEST, now.tilt()), Math.max(View.STEEPEST, now.tilt())));
    }
    /** What is being drawn is not needed any more. */
    private void give() { epoch++; for (var square : squares.values()) square.plain = null; }
    /** Where the map is going to, in pixels for each second. */
    private void pace(View now) {
        boolean same = last != null && last.sameAngle(now) && last.scale() == now.scale();
        double part = 0.12;
        speedX += ((same ? last.left(0, 0) - now.left(0, 0) : 0) * 60 - speedX) * part;
        speedY += ((same ? last.top(0, 0, 0) - now.top(0, 0, 0) : 0) * 60 - speedY) * part;
        last = now;
    }

    private void work(Terrain land, View next, boolean held) {
        var seen = Area.of(next, 0, 0, 0);
        double limitX = next.width() * 0.5, limitY = next.height() * 0.5, ahead = Math.clamp(speedX * 0.4, -limitX, limitX), down = Math.clamp(speedY * 0.4, -limitY, limitY);
        // More of what is around the view is made ready while the map moves.
        var wide = Area.of(next, Math.hypot(speedX, speedY) > 20 ? 0.18 : 0.04, ahead, down);
        double midX = (-next.left(0, 0) + next.width() / 2.0 + ahead / 2) / SIDE - 0.5, midY = (-next.top(0, 0, 0) + next.height() / 2.0 + down / 2) / SIDE - 0.5;
        var first = new ArrayList<Spot>();
        var edges = new ArrayList<Spot>();
        var later = new ArrayList<Spot>();
        missing = bare = 0;
        for (int y = wide.top; y <= wide.bottom; y++) for (int x = wide.left; x <= wide.right; x++) {
            var spot = new Spot(goal, x, y);
            var square = squares.get(spot);
            boolean visible = x >= seen.left && x <= seen.right && y >= seen.top && y <= seen.bottom;
            if (square != null) square.used = frame;
            if (visible && square == null) { missing++; if (!covered(spot)) bare++; }
            if (making.contains(spot)) continue;
            if (square == null) (visible ? first : later).add(spot);
            else if (visible && !square.smooth) edges.add(spot);
        }
        // Where nothing sharp can stand in, a quick picture comes first.
        if (bare * 8 > seen.count() && !rough.covers(next)) rough.rough(land, next.sized((int) (next.width() * 1.3), (int) (next.height() * 1.3)).aligned(), Artist.HELPERS, 28, goal.leaves);
        // The map is about to turn, and then this is what turns.
        else if (held && missing == 0 && !rough.covers(next)) rough.rough(land, larger(next), Artist.HELPERS, 70, goal.leaves);
        else rough.take();
        if (rough.busy()) return;
        if (missing == 0 && !held) rough.clear();
        // The middle first, or what comes into view next.
        var order = Comparator.<Spot>comparingDouble(k -> Math.hypot(k.x - midX, k.y - midY));
        int threads = Artist.HELPERS;
        ask(first, order, threads * 3, false);
        // There is no hurry with the edges and with what is not in view, so fewer threads do them.
        if (first.isEmpty()) {
            ask(edges, order, Math.max(1, (threads + 1) / 2), true);
            if (edges.isEmpty() || Math.hypot(speedX, speedY) > 60) ask(later, order, Math.max(1, threads / 4), false);
        }
        settled = missing == 0 && edges.isEmpty() && later.isEmpty() && making.isEmpty();
        int room = Math.clamp(seen.count() * 6L, 512, 2048);
        if (squares.size() > room) {
            var old = squares.entrySet().stream().filter(e -> e.getValue().used < frame - 2).sorted(Comparator.comparingLong(e -> e.getValue().used)).limit(squares.size() - room).map(Map.Entry::getKey).toList();
            for (var spot : old) free.add(squares.remove(spot).place);
        }
    }
    /** Starts what is most urgent, as long as no more than this is under way. */
    private void ask(List<Spot> wanted, Comparator<Spot> order, int most, boolean smooth) {
        int room = most - making.size();
        if (room <= 0 || wanted.isEmpty()) return;
        wanted.sort(order);
        int mine = epoch;
        for (var spot : wanted.subList(0, Math.min(room, wanted.size()))) {
            var square = squares.get(spot);
            int[] plain = square == null ? null : square.plain;
            making.add(spot);
            Artist.later(spot.level.leaves, () -> epoch != mine, tracer -> {
                Done result = new Done(spot, null, smooth, false);
                try {
                    if (tracer != null) {
                        var origin = spot.level.origin();
                        int left = spot.x * SIDE, top = spot.y * SIDE;
                        int[] pixels = plain;
                        if (pixels == null) tracer.paint(origin, left, top, SIDE, SIDE, pixels = new int[SIDE * SIDE], 0, SIDE);
                        if (smooth && epoch == mine) { var soft = new int[SIDE * SIDE]; tracer.smooth(origin, left, top, SIDE, pixels, soft); pixels = soft; }
                        if (epoch == mine) result = new Done(spot, pixels, smooth, false);
                    }
                } catch (RuntimeException | OutOfMemoryError e) {
                    World.log("Could not draw the map", e);
                    result = new Done(spot, null, smooth, true);
                }
                done.add(result);
            });
        }
    }
    /** Puts what is ready on the graphics card. */
    private void take() {
        for (int i = 0; i < UPLOADS; ) {
            var next = done.poll();
            if (next == null) return;
            making.remove(next.spot);
            // After a failure, it does not try again in every frame.
            if (next.failed) waitUntil = System.nanoTime() + 2_000_000_000L;
            if (next.pixels == null) continue;
            i++;

            var square = squares.computeIfAbsent(next.spot, k -> new Square(place()));
            square.smooth = next.smooth;
            square.plain = next.smooth ? null : next.pixels;
            square.used = frame;
            upload.clear();
            upload.asIntBuffer().put(next.pixels);
            int at = square.place % (ACROSS * ACROSS);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(sheets.get(square.place / (ACROSS * ACROSS)).texture, upload, 0, 0, at % ACROSS * SIDE, at / ACROSS * SIDE, SIDE, SIDE);
        }
    }
    private int place() {
        if (free.isEmpty()) {
            var device = RenderSystem.getDevice();
            var texture = device.createTexture(() -> "ExileUtilities map squares", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, SHEET, SHEET, 1, 1);
            int from = sheets.size() * ACROSS * ACROSS;
            sheets.add(new Sheet(texture, device.createTextureView(texture)));
            for (int i = 0; i < ACROSS * ACROSS; i++) free.add(from + i);
        }
        return free.poll();
    }
    /** Whether a square from another zoom shows the middle of this one. */
    private boolean covered(Spot spot) {
        for (var level : levels) {
            if (level == goal || !near(level, goal.scale) || !level.angle(goal.origin())) continue;
            double ratio = level.scale / goal.scale;
            if (squares.containsKey(new Spot(level, (int) Math.floor((spot.x + 0.5) * ratio), (int) Math.floor((spot.y + 0.5) * ratio)))) return true;
        }
        return false;
    }
    /** Whether the pictures of a level still look right at this scale. */
    private static boolean near(Level level, double scale) { return scale / level.scale < 3.5 && scale / level.scale > 0.4; }

    /** The heights of the land in view, for the player's marker and for clicks beside a cliff. */
    private void exact(Terrain land, View next) {
        // Don't queue a trail of obsolete camera regions behind the terrain worker.
        if (exacting) return;
        if (exact != null && exact.scale() == next.scale() && exact.sameAngle(next) && Math.abs(next.left(exact.x(), exact.z()) - next.width() / 2.0) < next.width() * 0.2
                && Math.abs(next.top(exact.x(), exact.base(), exact.z()) - next.height() / 2.0) < next.height() * 0.2) return;
        exact = next;
        var view = next.sized((int) (next.width() * 1.4), (int) (next.height() * 1.4));
        exacting = true;
        Surveyor.worker().execute(() -> {
            try { land.exact(view); land.trim(); }
            finally { exacting = false; }
        });
    }

    // ---- Drawing ----

    boolean loading() { return !solid && !relief.unsupported(); }
    void draw(GuiGraphicsExtractor g, View camera, int color) {
        relief.warm(g);
        // Never mix projected CPU tiles with the GPU model, or replace the model with a
        // raster picture when the camera stops. The two paths have different sampling and depth.
        if (solid) {
            relief.draw(g, camera, veil, color);
            return;
        }
        if (loading()) return;
        // From the least to the most fitting, so that the sharpest one is on top.
        if (turning || goal == null) {
            var view = rough.view();
            if (view == null || view.width() * camera.scale() / view.scale() < camera.width()) for (var level : levels) if (near(level, camera.scale())) { level(g, camera, level, color); break; }
            rough.turned(g, camera, color);
            return;
        }
        if (camera.scale() != goal.scale || !whole(camera)) {
            rough.turned(g, camera, color);
            var some = new ArrayList<Level>();
            for (var level : levels) if (!level.equals(goal) && near(level, camera.scale()) && level.angle(camera)) some.add(level);
            some.sort(Comparator.comparingDouble(level -> Math.abs(Math.log(camera.scale() / level.scale))));
            for (int i = Math.min(3, some.size()) - 1; i >= 0; i--) level(g, camera, some.get(i), color);
        }
        level(g, camera, goal, color);
    }
    /** How a picture of this view has to be moved, stretched and turned to fit the camera. Only the ground at the height of the base ends up exactly in its place. */
    private static Matrix3x2f onto(View from, View camera) {
        double side = 1000;
        double[] a = from.ground(0, 0, camera.base()), b = from.ground(side, 0, camera.base()), c = from.ground(0, side, camera.base());
        double ax = camera.left(a[0], a[1]), ay = camera.top(a[0], camera.base(), a[1]), bx = camera.left(b[0], b[1]), by = camera.top(b[0], camera.base(), b[1]), cx = camera.left(c[0], c[1]), cy = camera.top(c[0], camera.base(), c[1]);
        return new Matrix3x2f((float) ((bx - ax) / side), (float) ((by - ay) / side), (float) ((cx - ax) / side), (float) ((cy - ay) / side), (float) ax, (float) ay);
    }

    private void level(GuiGraphicsExtractor g, View camera, Level level, int color) {
        boolean same = level.angle(camera), sharp = same && level.scale == camera.scale();
        var origin = level.origin();
        // Positions are counted from a square in view. In the middle of the world, they would be too large to be exact.
        double left, top, right, bottom;
        if (same) {
            double ratio = level.scale / camera.scale();
            left = -camera.left(0, 0) * ratio; top = -camera.top(0, 0, 0) * ratio; right = left + camera.width() * ratio; bottom = top + camera.height() * ratio;
        } else {
            left = top = 1e9; right = bottom = -1e9;
            for (int i = 0; i < 4; i++) {
                var at = camera.ground((i & 1) * camera.width(), (i >> 1) * camera.height(), camera.base());
                double x = origin.left(at[0], at[1]), y = origin.top(at[0], camera.base(), at[1]);
                left = Math.min(left, x); right = Math.max(right, x); top = Math.min(top, y); bottom = Math.max(bottom, y);
            }
        }
        int x0 = (int) Math.floor(left / SIDE), y0 = (int) Math.floor(top / SIDE), x1 = (int) Math.floor(right / SIDE), y1 = (int) Math.floor(bottom / SIDE);
        if ((x1 - x0 + 1L) * (y1 - y0 + 1L) > 6000) return;
        Matrix3x2f to;
        if (sharp) to = new Matrix3x2f().translation((float) (Math.rint(camera.left(0, 0)) + x0 * (double) SIDE), (float) (Math.rint(camera.top(0, 0, 0)) + y0 * (double) SIDE));
        else if (same) {
            double ratio = camera.scale() / level.scale;
            to = new Matrix3x2f((float) ratio, 0, 0, (float) ratio, (float) (camera.left(0, 0) + x0 * SIDE * ratio), (float) (camera.top(0, 0, 0) + y0 * SIDE * ratio));
        } else {
            // The same picture with the first square in its corner.
            to = onto(new View(0, 0, level.scale, level.yaw, level.tilt, 0, -2 * x0 * SIDE, -2 * y0 * SIDE), camera);
        }
        var pose = new Matrix3x2f(g.pose()).mul(to);
        var parts = new float[sheets.size()][];
        var counts = new int[sheets.size()];
        float inset = sharp ? 0 : 0.5F / SHEET;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            var square = squares.get(new Spot(level, x, y));
            if (square == null) continue;
            square.used = frame;
            int sheet = square.place / (ACROSS * ACROSS), at = square.place % (ACROSS * ACROSS), n = counts[sheet]++ * 8;
            if (parts[sheet] == null) parts[sheet] = new float[ACROSS * ACROSS * 8];
            var all = parts[sheet];
            all[n] = (x - x0) * SIDE; all[n + 1] = (y - y0) * SIDE; all[n + 2] = all[n] + SIDE; all[n + 3] = all[n + 1] + SIDE;
            all[n + 4] = (at % ACROSS) / (float) ACROSS + inset; all[n + 5] = (at / ACROSS) / (float) ACROSS + inset;
            all[n + 6] = (at % ACROSS + 1) / (float) ACROSS - inset; all[n + 7] = (at / ACROSS + 1) / (float) ACROSS - inset;
        }
        var bounds = Shade.everywhere(g);
        for (int i = 0; i < parts.length; i++) if (counts[i] > 0) Shade.squares(g, sheets.get(i).view, !sharp, pose, parts[i], counts[i], color, bounds);
    }

    private void empty() {
        epoch++;
        squares.clear();
        levels.clear();
        done.clear();
        making.clear();
        rough.clear();
        goal = null;
        solid = false;
        turning = settled = false;
        last = exact = lastCamera = null;
        free.clear();
        for (int i = 0; i < sheets.size() * ACROSS * ACROSS; i++) free.add(i);
    }
    void close() {
        empty();
        relief.close();
        solid = false;
        rough.close();
        free.clear();
        for (var sheet : sheets) { sheet.view.close(); sheet.texture.close(); }
        sheets.clear();
        exact = null;
    }
}
