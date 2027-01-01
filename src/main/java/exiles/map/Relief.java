package exiles.map;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendEquation;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

/**
 * The large map in 3D while it moves: the blocks in view as shapes on the graphics card, which draws them anew for each frame.
 * So the map is as sharp while it turns as it is when it stands still. Only the pieces of the world around the view are kept.
 * Use it on the render thread only.
 */
final class Relief {
    /** Below this many pixels for each block, blocks have plain colours, and then 2, 4 and 8 of them become one. */
    private static final double[] DETAIL = {1.9, 1.1, 0.6, 0.28}, SIMPLE_DETAIL = {9, 2.8, 1.1, 0.5};
    private static final double HYSTERESIS = 0.12;
    private static final int[] STEPS = {0, 1, 2, 4, 8};
    /** The same as step 1, but with leaves that can fade. */
    static final int APART = 3;
    /** From the finest to the coarsest. */
    private static final List<Integer> ORDER = List.of(0, APART, 1, 2, 4, 8);
    /** How many blocks become one. Step 0 has all details, and step 1 plain blocks. */
    private static int blocks(int step) { return step == APART ? 1 : Math.max(1, step); }
    /** How many blocks along each side of a piece. */
    private static int side(int step) { return step == 0 ? Carver.SIDE : Molder.SIDE * blocks(step); }
    /** How many bytes of shapes stay on the graphics card, and how many go there in one frame. */
    private static long most() { return (MapBook.data.simple ? 200L : 768L) << 20; }
    // Limit GPU upload work while the user is moving rather than sacrificing geometry quality.
    private static final int MOVING_UPLOAD = 2 << 20, IDLE_UPLOAD = 6 << 20, STEP = 256;
    /** Reserve some space for the entire lowest-detail world. It is never discarded. */
    private static final long BASELINE_RESERVE = 24L << 20;

    private static final RenderPassLayout PASS = RenderPassLayout.simple("ExileUtilities map", GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
    private static final BindGroupLayout GROUP = BindGroupLayout.builder().withUniform("MapPiece", UniformType.UNIFORM_BUFFER).withUniform("Shapes", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_UINT)
            .withUniform("Skins", UniformType.COMBINED_IMAGE_SAMPLER).build();
    /** Over what is there already, without a change to its area. */
    private static final ColorTargetState OVER = new ColorTargetState(new BlendFunction(new BlendEquation(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendOp.ADD), new BlendEquation(BlendFactor.ZERO, BlendFactor.ONE, BlendOp.ADD)));
    private static final RenderPipeline SIDES = full("SIDE"), COARSE = full("COARSE"), LOOSE = full("SHAPE"), CLEAR = clear("SHAPE"),
            // Of the leaves that fade, only the first ones are seen. They get their own picture.
            LEAVES = leaves("SHAPE"), LEAVES_CUBES = leaves("CUBE"), LEAVES_COARSE = leaves("COARSE");
    private static RenderPipeline full(String shape) { return pipeline("full", shape, ColorTargetState.DEFAULT, CompareOp.GREATER_THAN_OR_EQUAL, true, "FULL"); }
    private static RenderPipeline clear(String shape) { return pipeline("clear", shape, OVER, CompareOp.GREATER_THAN_OR_EQUAL, false, "CLEAR"); }
    private static RenderPipeline leaves(String shape) { return pipeline("leaves", shape, ColorTargetState.DEFAULT, CompareOp.GREATER_THAN_OR_EQUAL, true, "LEAVES"); }
    private static RenderPipeline pipeline(String name, String shape, ColorTargetState color, CompareOp depth, boolean write, String kind) {
        return RenderPipeline.builder().withLocation(name("pipeline/map_blocks_" + name + "_" + shape.toLowerCase(java.util.Locale.ROOT))).withBindGroupLayout(GROUP).withVertexShader(name("core/map_blocks")).withFragmentShader(name("core/map_blocks"))
                .withShaderDefine(kind).withShaderDefine(shape).withColorTargetState(color).withDepthStencilState(new DepthStencilState(depth, write)).withCull(false).withPrimitiveTopology(PrimitiveTopology.QUADS).build();
    }
    /** Gets the programs for the graphics card ready on another thread, because that takes longer than a frame. */
    private static final class Programs {
        private static final Map<RenderPipeline, java.util.concurrent.CompletableFuture<CompiledRenderPipeline.Pending>> under = new HashMap<>();
        private static final Map<RenderPipeline, CompiledRenderPipeline> all = new HashMap<>();
        private static boolean started, failed;

        static CompiledRenderPipeline of(RenderPipeline pipeline) { return all.get(pipeline); }
        static boolean ready() {
            if (failed) return false;
            try {
                if (!started) {
                    started = true;
                    var source = new Source(read("vsh"), read("fsh"));
                    for (var pipeline : List.of(SIDES, COARSE, LOOSE, CLEAR, LEAVES, LEAVES_CUBES, LEAVES_COARSE))
                        under.put(pipeline, RenderSystem.getPipelineBuilder().compilePipeline(pipeline, PASS.subpass(0), source, net.minecraft.util.Util.backgroundExecutor()));
                }
                // The rest of the work is done here, at most once in a frame.
                for (var i = under.entrySet().iterator(); i.hasNext(); ) {
                    var next = i.next();
                    if (!next.getValue().isDone()) continue;
                    var made = next.getValue().join().finishCompile();
                    if (made == null || made.isClosed()) throw new IllegalStateException("No program for " + next.getKey().getLocation());
                    all.put(next.getKey(), made);
                    i.remove();
                    break;
                }
                return under.isEmpty();
            } catch (RuntimeException | java.io.IOException e) {
                World.log("The graphics card cannot draw the moving map, so the quick picture stays", e);
                failed = true;
                return false;
            }
        }
        private static String read(String kind) throws java.io.IOException {
            try (var in = Relief.class.getResourceAsStream("/assets/exiles_utilities/shaders/core/map_blocks." + kind)) { return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
        }
        private record Source(String vertex, String fragment) implements ShaderSource {
            @Override public String getShader(Identifier name, ShaderType type) { return type == ShaderType.VERTEX ? vertex : fragment; }
            @Override public CachedIncludeSource getInclude(Identifier name) { return null; }
            @Override public void close() {}
        }
    }
    private static Identifier name(String path) { return Identifier.fromNamespaceAndPath("exiles_utilities", path); }

    /** A piece on the graphics card. An empty one has no shapes. */
    private static final class Held {
        final int step, x, z, low, high;
        final int[] starts;
        final int[][] ways;
        final GpuBuffer shapes;
        final long size;
        long used;
        Held(Spot spot, Carver.Piece piece) {
            step = spot.step; x = spot.x; z = spot.z; low = piece.low(); high = piece.high(); starts = piece.starts(); ways = piece.ways();
            size = starts[Carver.KINDS] * 4L;
            shapes = size == 0 ? null : RenderSystem.getDevice().createBuffer(() -> "ExileUtilities map piece", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, piece.shapes().position(0).limit((int) size));
        }
        void close() { if (shapes != null) shapes.close(); }
    }
    /** Each piece has the same number of steps along its sides, and a step is as many blocks as become one. */
    private record Spot(int step, int x, int z) {}
    private record Done(int epoch, Spot spot, Carver.Piece piece, boolean failed) {}
    private record Drawn(View view, float leaves, int times, int step) {}
    private record Bounds(int low, int high) {}

    private final Map<Spot, Held> pieces = new HashMap<>();
    /** Keep conservative mesh bounds even if GPU memory for that piece is reclaimed. */
    private final Map<Spot, Bounds> bounds = new HashMap<>();
    private final Set<Spot> making = new HashSet<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private volatile int epoch;
    private Skins skins = new Skins();
    private long frame, size, waitUntil;
    private int fashion, changes, shown = -1, wanted = -1;
    /** Some graphics cards cannot hold as many shapes in one place. */
    private boolean unable;
    private GpuTexture color, depth, veil;
    private GpuTextureView colorView, depthView, veilView;
    private GpuBuffer places;
    private ByteBuffer numbers = ByteBuffer.allocateDirect(0);
    private Drawn drawn;

    /** Whether the player selected the reduced-detail geometry setting. */
    private boolean simple() { return MapBook.data.simple; }
    boolean unsupported() { return unable || Programs.failed; }
    private static double scale(View view) {
        // A larger window shows more land at the same zoom.
        return view.scale() * 1920 / Math.max(view.width(), view.height() * 16 / 9.0);
    }
    /** A single boundary must be crossed by more than a little before geometry changes.
     *  The choice uses the camera that is actually drawn, not where the camera is heading. */
    static int stableStep(double scale, boolean simple, boolean clearLeaves, int slow, int previous) {
        // Frame time is deliberately not a geometry parameter; only the selected quality and zoom are.
        var edges = simple ? SIMPLE_DETAIL : DETAIL;
        int rank = 0;
        while (rank < edges.length && scale < edges[rank]) rank++;
        int old = rank(previous);
        if (old >= 0) {
            while (old > rank && scale >= edges[old - 1] * (1 + HYSTERESIS)) old--;
            while (old < rank && scale < edges[old] * (1 - HYSTERESIS)) old++;
            rank = old;
        }
        // The separated-leaf version of a plain block is the same geometry size across the whole zoom band.
        // Never rebuild/swap from step 1 to APART just because one opacity sample crosses 1.
        int step = STEPS[rank];
        return step == 1 && clearLeaves ? APART : step;
    }
    private static int rank(int step) {
        for (int i = 0; i < STEPS.length; i++) if (STEPS[i] == (step == APART ? 1 : step)) return i;
        return -1;
    }
    private static int coarser(int step) { return STEPS[Math.min(STEPS.length - 1, rank(step) + 1)]; }
    /** Select only a complete view: never paint in one LOD piecemeal over another.
     *  If the requested LOD is still being made, preserve the currently visible complete LOD. */
    static int completeStep(int wanted, int shown, java.util.function.IntPredicate complete) {
        if (complete.test(wanted)) return wanted;
        if (shown >= 0 && complete.test(shown)) return shown;
        int at = ORDER.indexOf(wanted);
        for (int distance = 1; distance < ORDER.size(); distance++) {
            int coarse = at + distance, fine = at - distance;
            if (coarse < ORDER.size() && complete.test(ORDER.get(coarse))) return ORDER.get(coarse);
            if (fine >= 0 && complete.test(ORDER.get(fine))) return ORDER.get(fine);
        }
        return -1;
    }
    /** During continuous movement geometry may become coarser, but must never become finer.
     * This prevents repeated promotion/demotion as newly exposed strips of the model load.
     * Once the actual camera is idle, completeStep may restore the requested detail. */
    static int movingStep(int wanted, int shown, java.util.function.IntPredicate complete) {
        if (shown < 0) return complete.test(8) ? 8 : completeStep(wanted, shown, complete);
        int old = rank(shown);
        if (rank(wanted) > old && complete.test(wanted)) return wanted;
        if (complete.test(shown)) return shown;
        if (rank(wanted) == old && complete.test(wanted)) return wanted;
        for (int step : ORDER) if (rank(step) >= old && complete.test(step)) return step;
        return -1;
    }
    /** All pieces of the lowest-detail model; small enough to keep resident after the first pass.
     *  This is the same static world no matter where the user pans, turns, or zooms. */
    private static List<Spot> baseline() {
        int step = 8, side = side(step);
        var result = new ArrayList<Spot>();
        for (int z = Math.floorDiv(World.NORTH - 32, side); z <= Math.floorDiv(World.SOUTH + 32, side); z++)
            for (int x = Math.floorDiv(World.WEST - 32, side); x <= Math.floorDiv(World.EAST + 32, side); x++) result.add(new Spot(step, x, z));
        return List.copyOf(result);
    }
    private static final List<Spot> BASELINE = baseline();

    /** The same as below, but a graphics card that cannot do this only loses the sharp picture, not the game. */
    boolean want(View now, View next, int threads, boolean around, float leaves) {
        try { return !unable && follow(now, next, threads, around, leaves); }
        catch (RuntimeException e) { give(e); return false; }
    }
    private void give(RuntimeException e) {
        World.log("The graphics card cannot draw the moving map, so the quick picture stays", e);
        unable = true;
        shown = -1;
        try { close(); } catch (RuntimeException again) { World.log("Could not clean up the map", again); }
    }
    /** Makes what these views need, and then what is around the second one, on at most so many threads. Returns whether all in the first one is there. */
    private boolean follow(View now, View next, int threads, boolean around, float leaves) {
        if (fashion != Artist.fashion()) { fashion = Artist.fashion(); empty(); skins.close(); skins = new Skins(); }
        // As long as the map stands still and all is there, there is nothing to do.
        var calm = new Calm(now, next, around, simple(), leaves, changes);
        if (calm.equals(rest) && making.isEmpty()) return shown >= 0;
        rest = null;
        frame++;
        take(around || shown < 0);
        if (unable || !Programs.ready() || now.width() < 1 || now.height() < 1) return false;
        wanted = stableStep(scale(now), simple(), MapBook.data.clearLeaves, 0, wanted);
        // Build the whole small, pinned model before allowing interaction. This guarantees a
        // solid depth-correct world even after a sudden pan to a region we have never visited.
        if (!complete(BASELINE)) {
            var missing = new LinkedHashSet<Spot>();
            request(missing, BASELINE, now);
            schedule(missing, Math.min(threads, 8) * 2 - making.size());
            return false;
        }
        var visible = new HashMap<Integer, List<Spot>>();
        java.util.function.IntFunction<List<Spot>> at = step -> visible.computeIfAbsent(step, k -> seen(now, k));
        long baseBytes = BASELINE.stream().map(pieces::get).filter(java.util.Objects::nonNull).mapToLong(h -> h.size).sum();
        long budget = Math.max(0, most() - Math.max(BASELINE_RESERVE, baseBytes));
        int need = affordable(wanted, at, budget);
        java.util.function.IntPredicate available = step -> complete(at.apply(step)) && (step == 8 || bytes(at.apply(step)) <= budget);
        shown = around ? completeStep(need, shown, available) : movingStep(need, shown, available);
        // Only fall back to free cache space when the actual loaded meshes (not an estimate
        // from a few dense buildings) are already close to exhausting the resident budget.
        if (shown >= 0 && shown != need && shown != 8 && size > most() * 95 / 100
                && bytes(at.apply(shown)) + bytes(at.apply(need)) > budget * 97 / 100) shown = 8;

        var protectedNow = new HashSet<Spot>();
        if (shown >= 0) keep(at.apply(shown), protectedNow);
        var buildingNow = new HashSet<Spot>();
        keep(at.apply(need), buildingNow);
        int ahead = affordable(stableStep(scale(next), simple(), MapBook.data.clearLeaves, 0, wanted), step -> seen(next, step), budget);
        var future = seen(next, ahead);
        // Maintain a nearer fallback as well as the pinned whole-world baseline. This avoids
        // dropping from individually textured blocks all the way to eight-block geometry at an unready edge.
        int guard = coarser(need);
        if (guard == 1 && MapBook.data.clearLeaves) guard = APART;
        var guardArea = guard == 8 ? BASELINE : orbit(now, guard);
        var local = new HashSet<Spot>();
        keep(guardArea, local);
        var neighbourhood = need == 8 ? BASELINE : orbit(next, need);
        keep(neighbourhood, local);
        // Trim before queuing more work; the chosen whole view and the coarse world are safe.
        trim(protectedNow, buildingNow, local);
        var order = new LinkedHashSet<Spot>();
        if (shown < 0 || shown == 8) request(order, at.apply(guard), now);
        request(order, at.apply(need), now);
        if (shown >= 0 && shown != need && shown != 8) {
            request(order, seen(next, shown), next);
            request(order, orbit(now, shown), now);
        }
        request(order, future, next);
        var later = new LinkedHashSet<Spot>();
        if (size < most() * 9 / 10) {
            request(later, guardArea, now);
            // When moving use a few neighbouring tiles, not full idle worker throughput.
            // At rest make the rest of the local orbit region ready, centred on the camera.
            request(later, neighbourhood, next);
        }
        int room = (around ? Math.min(threads, 6) * 2 : Math.min(threads, 4)) - making.size();
        room = schedule(order, room);
        if (size < most() * 9 / 10) schedule(later, room);
        if (now.equals(next) && order.isEmpty() && (later.isEmpty() || size >= most() * 9 / 10) && making.isEmpty()) rest = new Calm(now, next, around, simple(), leaves, changes);
        return shown >= 0;
    }
    private boolean complete(List<Spot> spots) { return spots.stream().allMatch(pieces::containsKey); }
    private long bytes(List<Spot> spots) { return spots.stream().map(pieces::get).filter(java.util.Objects::nonNull).mapToLong(h -> h.size).sum(); }
    private int schedule(Set<Spot> order, int room) {
        if (System.nanoTime() < waitUntil) return room;
        for (var spot : order) {
            if (room <= 0) break;
            if (making.add(spot)) { room--; make(spot); }
        }
        return room;
    }
    /** Avoid demanding an unreasonably large detailed model on a small GPU or a very wide screen.
     *  Estimate from a few already built visible pieces; defer to a coarser complete mesh when needed. */
    private int affordable(int choice, java.util.function.IntFunction<List<Spot>> at, long budget) {
        while (choice != 8) {
            var spots = at.apply(choice);
            long known = spots.stream().filter(pieces::containsKey).count();
            long bytes = bytes(spots);
            // Sparse outskirts and dense structures vary enormously in size. A handful of
            // tiles is not enough evidence to downgrade an otherwise healthy view.
            if (bytes <= budget && (known == 0 || known * 4 < spots.size() * 3 || bytes <= budget * known * 12 / (spots.size() * 10))) break;
            choice = coarser(choice);
            if (choice == 1 && MapBook.data.clearLeaves) choice = APART;
        }
        return choice;
    }
    private void keep(List<Spot> spots, Set<Spot> protectedSpots) {
        for (var spot : spots) {
            var held = pieces.get(spot);
            if (held != null) { held.used = frame; protectedSpots.add(spot); }
        }
    }
    private void request(Set<Spot> order, List<Spot> spots, View near) {
        var missing = new ArrayList<Spot>();
        for (var spot : spots) {
            var held = pieces.get(spot);
            if (held != null) held.used = frame;
            else if (!making.contains(spot) && !order.contains(spot)) missing.add(spot);
        }
        missing.sort(Comparator.comparingDouble(s -> Math.hypot((s.x + 0.5) * side(s.step) - near.x(), (s.z + 0.5) * side(s.step) - near.z())));
        order.addAll(missing);
    }
    private record Calm(View now, View next, boolean around, boolean simple, float leaves, int changes) {}
    private Calm rest;
    /** The caller reserved a slot in making before reaching this method. */
    private void make(Spot spot) {
        int mine = epoch;
        Artist.carve(skins, tool -> {
            Carver.Piece piece = null;
            boolean failed = false;
            try { if (tool != null && epoch == mine) piece = spot.step == 0 ? tool.carver().carve(spot.x, spot.z, () -> epoch != mine) : tool.molder().mold(spot.x, spot.z, blocks(spot.step), spot.step == APART, () -> epoch != mine); }
            catch (RuntimeException | OutOfMemoryError e) { World.log("Could not make a piece of the map", e); failed = true; }
            done.add(new Done(mine, spot, piece, failed));
        });
    }
    private void take(boolean idle) {
        int bytes = 0, uploads = 0;
        for (Done next; uploads < (idle ? 12 : 3) && bytes < (idle ? IDLE_UPLOAD : MOVING_UPLOAD) && (next = done.poll()) != null; ) {
            if (next.epoch != epoch) continue;
            making.remove(next.spot);
            if (next.failed) waitUntil = System.nanoTime() + 2_000_000_000L;
            if (next.piece == null) continue;
            if (next.piece.starts()[Carver.KINDS] / 4 > RenderSystem.getDevice().getDeviceInfo().limits().maxTexelBufferElements()) { unable = true; empty(); return; }
            var held = new Held(next.spot, next.piece);
            if (held.size != 0) uploads++;
            bounds.put(next.spot, new Bounds(held.low, held.high));
            held.used = frame;
            var old = pieces.put(next.spot, held);
            if (old != null) { size -= old.size; old.close(); }
            size += held.size;
            bytes += (int) held.size;
            changes++;
        }
    }
    /** Do not evict the active visible pieces (including an older complete LOD) when uploading a new one.
     *  The whole coarse baseline is pinned; spare cache space belongs to the new view before other work. */
    private void trim(Set<Spot> visible, Set<Spot> building, Set<Spot> local) {
        long max = most();
        // Places that the player left make room early. Otherwise they fill the cache, and nothing around the new place is made ahead.
        if (size > max * 85 / 100) for (var entry : pieces.entrySet().stream().filter(e -> e.getValue().size > 0 && e.getKey().step != 8 && !visible.contains(e.getKey()) && !building.contains(e.getKey()) && !local.contains(e.getKey()))
                .sorted(Comparator.comparingLong(e -> e.getValue().used)).toList()) {
            pieces.remove(entry.getKey());
            size -= entry.getValue().size;
            entry.getValue().close();
            changes++;
            if (size <= max * 70 / 100) break;
        }
        if (size <= max) return;
        var old = pieces.entrySet().stream().filter(e -> e.getKey().step != 8 && !visible.contains(e.getKey()))
                .sorted(Comparator.<Map.Entry<Spot, Held>>comparingInt(e -> building.contains(e.getKey()) ? 2 : local.contains(e.getKey()) ? 1 : 0).thenComparingLong(e -> e.getValue().used)).toList();
        for (var entry : old) {
            var held = entry.getValue();
            pieces.remove(entry.getKey());
            size -= held.size;
            held.close();
            changes++;
            if (size <= max) return;
        }
    }
    /** A bounded, conservative local 360-degree orbit envelope. Quantization lets consecutive
     * camera frames reuse it; the outward rounding and pan margin cover the actual pose.
     * No fine world-wide prewarm: the local region is at most a modest nearby tile neighbourhood. */
    private record OrbitKey(int step, int x, int z, int zoom, int tilt, int base, int width, int height) {}
    private final Map<Integer, OrbitKey> orbitKeys = new HashMap<>();
    private final Map<Integer, List<Spot>> orbits = new HashMap<>();
    private List<Spot> orbit(View view, int step) {
        if (step == 8) return BASELINE;
        int side = side(step);
        var key = new OrbitKey(step, (int)Math.floor(view.x()/side), (int)Math.floor(view.z()/side),
                (int)Math.floor(Math.log(view.scale())/Math.log(1.1)), (int)Math.floor(view.tilt()/0.08),
                (int)Math.floor(view.base()/32), view.width(), view.height());
        if (key.equals(orbitKeys.get(step))) return orbits.get(step);
        double x = (key.x + 0.5) * side, z = (key.z + 0.5) * side, scale = Math.pow(1.1, key.zoom),
                tilt = Math.max(View.LOWEST, key.tilt * 0.08 - 0.08), base = (key.base + 0.5) * 32;
        double across = view.width() * 0.55 / scale, down = view.height() * 0.55 / scale;
        double pan = side * 1.5, height = Math.max(Math.abs(-64 - base), Math.abs(320 - base)) + 16;
        double radius = Math.hypot(across, (down + height * Math.cos(tilt)) / Math.sin(tilt)) + pan;
        int x0 = Math.floorDiv((int)Math.floor(Math.max(x - radius, World.WEST - 32)), side), x1 = Math.floorDiv((int)Math.floor(Math.min(x + radius, World.EAST + 32)), side),
                z0 = Math.floorDiv((int)Math.floor(Math.max(z - radius, World.NORTH - 32)), side), z1 = Math.floorDiv((int)Math.floor(Math.min(z + radius, World.SOUTH + 32)), side);
        var nearby = new ArrayList<Spot>();
        for (int pz = z0; pz <= z1; pz++) for (int px = x0; px <= x1; px++) {
            var spot = new Spot(step, px, pz);
            var known = bounds.get(spot);
            if (known != null && known.high < known.low) continue;
            double h = known == null ? height : Math.max(Math.abs(known.low - base), Math.abs(known.high - base)) + 16;
            double reach = Math.hypot(across, (down + h * Math.cos(tilt)) / Math.sin(tilt)) + pan;
            if (Math.hypot((px + 0.5) * side - x, (pz + 0.5) * side - z) <= reach) nearby.add(spot);
        }
        // Limit optional work even on the largest screen/lowest bank angle. The current view
        // is always requested independently; this cap only applies to speculative orbit tiles.
        nearby.sort(Comparator.comparingDouble(a -> Math.hypot((a.x + 0.5)*side-x, (a.z + 0.5)*side-z)));
        int cap = step == 0 ? 1600 : 900;
        var result = List.copyOf(nearby.subList(0, Math.min(cap, nearby.size())));
        orbitKeys.put(step, key);
        orbits.put(step, result);
        return result;
    }
    /** The pieces that reach into this view. As long as nobody knows how high a piece is, it could be as high as anything. */
    private List<Spot> seen(View view, int step) {
        double west = 1e9, east = -1e9, north = 1e9, south = -1e9;
        for (int i = 0; i < 8; i++) {
            var at = view.ground((i & 1) * view.width(), (i >> 1 & 1) * view.height(), i < 4 ? -64 : 320);
            west = Math.min(west, at[0]); east = Math.max(east, at[0]); north = Math.min(north, at[1]); south = Math.max(south, at[1]);
        }
        int side = side(step);
        int x0 = Math.floorDiv((int) Math.floor(Math.max(west, World.WEST - 32)), side), x1 = Math.floorDiv((int) Math.floor(Math.min(east, World.EAST + 32)), side), z0 = Math.floorDiv((int) Math.floor(Math.max(north, World.NORTH - 32)), side), z1 = Math.floorDiv((int) Math.floor(Math.min(south, World.SOUTH + 32)), side);
        var all = new ArrayList<Spot>();
        double half = side / 2.0 * (Math.abs(Math.cos(view.yaw())) + Math.abs(Math.sin(view.yaw()))) * view.scale(), flat = Math.sin(view.tilt()), up = Math.cos(view.tilt()) * view.scale();
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            double mx = (x + 0.5) * side, mz = (z + 0.5) * side, left = view.left(mx, mz);
            if (left + half < 0 || left - half > view.width()) continue;
            var spot = new Spot(step, x, z);
            var known = bounds.get(spot);
            if (known != null && known.high < known.low) continue; // this static piece has no exterior surfaces
            int low = known == null ? -64 : known.low, high = known == null ? 320 : known.high;
            double top = view.top(mx, view.base(), mz);
            if (top + half * flat - (low - view.base()) * up >= 0 && top - half * flat - (high - view.base()) * up <= view.height()) all.add(spot);
        }
        return all;
    }
    /** Draws the view over the whole screen. How much of the leaves is left goes from 0 to 1. */
    void draw(GuiGraphicsExtractor g, View view, float leaves, int shade) {
        // Fixed native-resolution rendering, with texture minification handled by the shader.
        int times = 1;
        // Unrelated background uploads are not a reason to redraw an already complete still view.
        var next = new Drawn(view, leaves, times, shown);
        if (!next.equals(drawn)) {
            try { render(view, leaves, times); drawn = next; }
            catch (RuntimeException e) { give(e); return; }
        }
        Shade.scene(g, colorView, veilStep(shown) ? veilView : null, view.width(), view.height(), shade);
    }
    private boolean warm;
    /** Call this before the first drawing. */
    void warm(GuiGraphicsExtractor g) {
        if (warm || unable || !Programs.ready()) return;
        warm = true;
        try { Shade.warm(g, skins.view()); } catch (RuntimeException e) { give(e); }
    }
    /** The nearest visible leaf always has its own depth-tested picture, even at full opacity.
     *  Switching the transparency/depth algorithm at opacity 1 makes the whole canopy pop. */
    static boolean veilStep(int shown) { return shown == APART || shown == 0; }
    private void render(View view, float leaves, int times) {
        long start = System.nanoTime();
        var device = RenderSystem.getDevice();
        int width = view.width() * times, height = view.height() * times;
        if (color == null || color.getWidth(0) != width || color.getHeight(0) != height) {
            drop();
            color = device.createTexture(() -> "ExileUtilities map in 3D", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            depth = device.createTexture(() -> "ExileUtilities map depth", GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, width, height, 1, 1);
            colorView = device.createTextureView(color);
            depthView = device.createTextureView(depth);
        }
        boolean fading = veilStep(shown);
        if (fading && veil == null) {
            veil = device.createTexture(() -> "ExileUtilities map leaves", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            veilView = device.createTextureView(veil);
        }
        double sin = Math.sin(view.yaw()), cos = Math.cos(view.yaw()), up = Math.sin(view.tilt()), flat = Math.cos(view.tilt()), dx = -sin * flat, dy = -up, dz = -cos * flat;
        for (int i = 0; i < Carver.WAYS; i++) seen[i] = i == 8 || Math.cos(i * Math.PI / 4) * dx + Math.sin(i * Math.PI / 4) * dz < 0.03;
        var list = new ArrayList<Held>();
        int most = 0;
        for (var spot : seen(view, shown)) {
            var held = pieces.get(spot);
            if (held == null || held.shapes == null) continue;
            held.used = frame;
            list.add(held);
            for (int k = 0; k < Carver.KINDS; k++) most = Math.max(most, quads(held, k));
        }
        // What is near comes first, because it hides what is behind it.
        list.sort(Comparator.comparingDouble(h -> h.x * dx + h.z * dz));
        if (numbers.capacity() < Math.max(1, list.size()) * STEP) numbers = ByteBuffer.allocateDirect(Math.max(64, list.size() * 2) * STEP).order(ByteOrder.nativeOrder());
        if (places == null || places.size() < numbers.capacity()) { if (places != null) places.close(); places = device.createBuffer(() -> "ExileUtilities map places", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, (long) numbers.capacity()); }
        double sx = 2 * view.scale() / view.width(), sy = 2 * view.scale() / view.height(), reach = 1000 + (view.width() + view.height()) / view.scale() * 1.5;
        boolean zero = device.getDeviceInfo().isZZeroToOne();
        double sz = zero ? 0.5 / reach : 1 / reach;
        var waters = skins.waters();
        numbers.clear();
        for (int i = 0; i < list.size(); i++) {
            var held = list.get(i);
            // Where the corner of the piece is, seen from the middle of the view.
            double x = held.x * side(shown) - view.x(), y = -64 - view.base(), z = held.z * side(shown) - view.z();
            numbers.position(i * STEP);
            four(sx * cos, 0, -sx * sin, sx * (x * cos - z * sin));
            four(sy * sin * up, -sy * flat, sy * cos * up, sy * ((x * sin + z * cos) * up - y * flat));
            four(-sz * dx, -sz * dy, -sz * dz, (zero ? 0.5 : 0) - sz * (x * dx + y * dy + z * dz));
            four(dx, dy, dz, sz * 0.004);
            four(view.scale(), 0.10 / up, leaves, blocks(shown));
            for (int tint : waters) numbers.putInt(tint);
        }
        var encoder = device.createCommandEncoder();
        if (!list.isEmpty()) encoder.writeToBuffer(places.slice(0, (long) list.size() * STEP), numbers.position(0).limit(list.size() * STEP));
        var skin = skins.view();
        var index = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var quads = index.getBuffer(Math.max(1, most) * 6);
        int out = World.OUTSIDE;
        try (var pass = encoder.createRenderPass(() -> "ExileUtilities map", PASS, colorView, Optional.of(new Vector4f((out & 255) / 255F, (out >> 8 & 255) / 255F, (out >> 16 & 255) / 255F, 1)), depthView, OptionalDouble.of(0))) {
            pass.setIndexBuffer(quads, index.type());
            int north = Carver.SIDES + (dz > 0 ? 1 : 2), west = Carver.SIDES + (dx > 0 ? 3 : 4);
            all(pass, shown == 0 ? SIDES : COARSE, skin, list, false, Carver.SIDES, north, west);
            if (shown == 0) {
                all(pass, LOOSE, skin, list, false, Carver.LOOSE);
                all(pass, CLEAR, skin, list, true, Carver.CLEAR);
            }
        }
        if (fading) try (var pass = encoder.createRenderPass(() -> "ExileUtilities map leaves", PASS, veilView, Optional.of(new Vector4f(0, 0, 0, 0)), depthView, OptionalDouble.empty())) {
            pass.setIndexBuffer(quads, index.type());
            all(pass, shown == 0 ? LEAVES_CUBES : LEAVES_COARSE, skin, list, false, Carver.LEAVES);
            if (shown == 0) all(pass, LEAVES, skin, list, false, Carver.FADING);
        }
        double ms = (System.nanoTime() - start) / 1e6;
        spent += ms; longest = Math.max(longest, ms); submissions++;
    }
    private void four(double a, double b, double c, double d) { numbers.putFloat((float) a).putFloat((float) b).putFloat((float) c).putFloat((float) d); }
    /** Draws these kinds of shapes from all pieces, and those furthest away first when it goes back. */
    private void all(RenderPass pass, RenderPipeline pipeline, GpuTextureView skin, List<Held> list, boolean back, int... kinds) {
        pass.setPipeline(Programs.of(pipeline));
        pass.setUniform("Skins", skin, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true));
        for (int n = 0; n < list.size(); n++) {
            int i = back ? list.size() - 1 - n : n;
            var held = list.get(i);
            boolean any = false;
            for (int kind : kinds) any |= quads(held, kind) > 0;
            if (!any) continue;
            pass.setUniform("MapPiece", places.slice((long) i * STEP, 112));
            pass.setUniform("Shapes", held.shapes);
            // A block of leaves has three sides, so it has twelve corners.
            for (int kind : kinds) {
                if (kind >= Carver.LEAVES) { if (quads(held, kind) > 0) pass.drawIndexed(quads(held, kind) * 6, 1, 0, held.starts[kind] / 4 * (kind == Carver.LEAVES && held.step == 0 ? 12 : 4), 0); continue; }
                // Neighbouring directions go together.
                var ways = held.ways[kind];
                for (int from = 0, to; from < Carver.WAYS; from = to + 1) {
                    for (to = from; to < Carver.WAYS && seen[to]; ) to++;
                    if (ways[to] > ways[from]) pass.drawIndexed((ways[to] - ways[from]) / 8 * 6, 1, 0, ways[from] / 8 * 4, 0);
                }
            }
        }
    }
    /** Which directions of shapes do not look away. */
    private final boolean[] seen = new boolean[Carver.WAYS];
    private static int quads(Held held, int kind) { return (held.starts[kind + 1] - held.starts[kind]) / Carver.words(kind) * (kind == Carver.LEAVES && held.step == 0 ? 3 : 1); }
    private void drop() {
        if (colorView != null) { colorView.close(); depthView.close(); color.close(); depth.close(); }
        if (veilView != null) { veilView.close(); veil.close(); }
        veil = null;
        veilView = null;
        color = depth = null;
        colorView = depthView = null;
        drawn = null;
    }
    private void empty() {
        epoch++;
        making.clear();
        done.clear();
        for (var held : pieces.values()) held.close();
        pieces.clear();
        bounds.clear();
        orbitKeys.clear(); orbits.clear();
        drawn = null;
        size = 0;
        changes++;
        shown = wanted = -1;
        rest = null;
        warm = false;
    }
    void close() {
        empty();
        drop();
        skins.close();
        skins = new Skins();
        if (places != null) places.close();
        places = null;
    }
    // CPU submission measurements are diagnostics only; no graphics timestamp queries or
    // adaptive LOD/sampling feedback while orbiting. Query reads can stall or fail on GL.
    private double spent, longest;
    private int submissions;
    String timed() {
        var all = String.format(java.util.Locale.ROOT, "render submission %.2f ms, longest %.2f ms, %d times, step %d, slow 0 (fixed quality)", spent / Math.max(1, submissions), longest, submissions, shown);
        spent = longest = submissions = 0;
        return all;
    }
    /** For the tests: pieces, megabytes and pieces under way. */
    String state() {
        var kinds = new long[Carver.KINDS];
        for (var held : pieces.values()) for (int i = 0; i < kinds.length; i++) kinds[i] += quads(held, i);
        return java.util.Arrays.toString(kinds) + " needs " + (pieces.values().stream().filter(h -> h.used >= frame).mapToLong(h -> h.size).sum() >> 20) + " MB, " + pieces.size() + " pieces, " + (size >> 20) + " MB, " + making.size() + " under way";
    }
}