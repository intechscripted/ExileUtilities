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
    private static final double[] DETAIL = {2.2, 1.1, 0.6, 0.28};
    private static final int[] STEPS = {0, 1, 2, 4, 8};
    /** The same as step 1, but with leaves that can fade. */
    private static final int APART = 3;
    /** From the finest to the coarsest. */
    private static final List<Integer> ORDER = List.of(0, APART, 1, 2, 4, 8);
    /** How many blocks become one. Step 0 has all details, and step 1 plain blocks. */
    private static int blocks(int step) { return step == APART ? 1 : Math.max(1, step); }
    /** How many blocks along each side of a piece. */
    private static int side(int step) { return step == 0 ? Carver.SIDE : Molder.SIDE * blocks(step); }
    /** How many bytes of shapes stay on the graphics card, and how many go there in one frame. */
    private static long most() { return (MapBook.data.simple ? 200L : 480L) << 20; }
    private static final int UPLOAD = 12 << 20, STEP = 256;

    private static final RenderPassLayout PASS = RenderPassLayout.simple("ExileUtilities map", GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
    private static final BindGroupLayout GROUP = BindGroupLayout.builder().withUniform("MapPiece", UniformType.UNIFORM_BUFFER).withUniform("Shapes", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_UINT)
            .withUniform("Skins", UniformType.COMBINED_IMAGE_SAMPLER).build();
    /** Over what is there already, without a change to its area. */
    private static final ColorTargetState OVER = new ColorTargetState(new BlendFunction(new BlendEquation(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendOp.ADD), new BlendEquation(BlendFactor.ZERO, BlendFactor.ONE, BlendOp.ADD)));
    private static final RenderPipeline SIDES = full("SIDE"), COARSE = full("COARSE"), LOOSE = full("SHAPE"), CLEAR = clear("SHAPE"), CLEAR_CUBES = clear("CUBE"),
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
                    for (var pipeline : List.of(SIDES, COARSE, LOOSE, CLEAR, CLEAR_CUBES, LEAVES, LEAVES_CUBES, LEAVES_COARSE))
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
    private record Drawn(View view, float leaves, int times, int step, int changes) {}

    private final Map<Spot, Held> pieces = new HashMap<>();
    private final Set<Spot> making = new HashSet<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private volatile int epoch;
    private Skins skins = new Skins();
    private long frame, size, waitUntil;
    private int fashion, changes, shown;
    /** Some graphics cards cannot hold as many shapes in one place. */
    private boolean unable;
    private GpuTexture color, depth, veil;
    private GpuTextureView colorView, depthView, veilView;
    private GpuBuffer places;
    private ByteBuffer numbers = ByteBuffer.allocateDirect(0);
    private Drawn drawn;

    /** Whether larger blocks have to do, because the player wants that or the graphics card is too slow. */
    private boolean simple() { return MapBook.data.simple || slow > 1; }
    private int step(View view, float leaves) {
        // A larger window shows more land at the same zoom.
        double scale = view.scale() * 1920 / Math.max(view.width(), view.height() * 16 / 9.0);
        // Very close, there is little land in view.
        if (simple()) return scale >= 9 && slow < 2 ? 0 : leaves < 1 ? APART : scale >= 2.8 ? 1 : scale >= 1.1 ? 2 : scale >= 0.5 ? 4 : 8;
        int i = 0;
        while (i < DETAIL.length && scale < DETAIL[i]) i++;
        return STEPS[i];
    }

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
        shown = -1;
        take();
        if (unable || !Programs.ready() || now.width() < 1 || now.height() < 1 || System.nanoTime() < waitUntil) return false;
        int step = step(next, leaves);
        var missing = new LinkedHashSet<Spot>();
        for (var view : now.equals(next) ? List.of(now) : List.of(now, next)) for (var spot : seen(view, step)) {
            var held = pieces.get(spot);
            if (held != null) held.used = frame; else missing.add(spot);
        }
        if (seen(now, step).stream().noneMatch(missing::contains)) shown = step;
        // While the zoom changes, the pieces from before are still good.
        else for (int i = 2, at = ORDER.indexOf(step); i < 8 && shown < 0; i++) {
            int other = at + (i % 2 == 0 ? i / 2 : -(i / 2));
            if (other >= 0 && other < ORDER.size() && seen(now, ORDER.get(other)).stream().allMatch(pieces::containsKey)) shown = ORDER.get(other);
        }
        boolean whole = missing.isEmpty();
        var order = new ArrayList<>(missing);
        var near = Comparator.<Spot>comparingDouble(s -> Math.hypot((s.x + 0.5) * side(s.step) - next.x(), (s.z + 0.5) * side(s.step) - next.z()));
        order.sort(near);
        if (whole && around) {
            // Coarser land around that stands in when the map moves on faster than this can follow.
            var wide = next.sized(next.width() * 2, next.height() * 2);
            int stand = step == 0 || step == APART ? 2 : Math.min(8, blocks(step) * 2);
            if (step < 4) for (int i = 0; i < 4; i++) for (var spot : seen(wide.turned(next.yaw() + i * Math.PI / 4, next.tilt()), stand)) {
                var held = pieces.get(spot);
                if (held == null) missing.add(spot); else held.used = frame;
            }
            order.addAll(missing);
            order.sort(near);
            missing.clear();
            // The map can turn at any moment, and then other land comes into view.
            for (int i = 0; i < 8; i++) for (double tilt : new double[]{Math.max(View.LOWEST, next.tilt() - 0.15), next.tilt()}) for (var spot : seen(next.turned(next.yaw() + i * Math.PI / 4, tilt), step)) {
                var held = pieces.get(spot);
                if (held == null) missing.add(spot); else held.used = frame;
            }
            var ring = new ArrayList<>(missing);
            ring.sort(near);
            order.addAll(ring);
        }
        int room = threads * 3 - making.size();
        long needed = 0;
        if (whole) for (var held : pieces.values()) if (held.used == frame) needed += held.size;
        if (needed < most() * 9 / 10) for (var spot : order) {
            if (room <= 0) break;
            if (making.contains(spot)) continue;
            room--;
            make(spot);
        }
        if (whole && now.equals(next) && making.isEmpty()) rest = new Calm(now, next, around, simple(), leaves, changes);
        return shown >= 0;
    }
    private record Calm(View now, View next, boolean around, boolean simple, float leaves, int changes) {}
    private Calm rest;
    private void make(Spot spot) {
        making.add(spot);
        int mine = epoch;
        Artist.carve(skins, tool -> {
            Carver.Piece piece = null;
            boolean failed = false;
            try { if (tool != null && epoch == mine) piece = spot.step == 0 ? tool.carver().carve(spot.x, spot.z, () -> epoch != mine) : tool.molder().mold(spot.x, spot.z, blocks(spot.step), spot.step == APART, () -> epoch != mine); }
            catch (RuntimeException | OutOfMemoryError e) { World.log("Could not make a piece of the map", e); failed = true; }
            done.add(new Done(mine, spot, piece, failed));
        });
    }
    private void take() {
        int bytes = 0;
        for (Done next; bytes < UPLOAD && (next = done.poll()) != null; ) {
            if (next.epoch != epoch) continue;
            making.remove(next.spot);
            if (next.failed) waitUntil = System.nanoTime() + 2_000_000_000L;
            if (next.piece == null) continue;
            if (next.piece.starts()[Carver.KINDS] / 4 > RenderSystem.getDevice().getDeviceInfo().limits().maxTexelBufferElements()) { unable = true; empty(); return; }
            var held = new Held(next.spot, next.piece);
            held.used = frame;
            var old = pieces.put(next.spot, held);
            if (old != null) { size -= old.size; old.close(); }
            size += held.size;
            bytes += (int) held.size;
            changes++;
        }
        long most = most();
        if (size <= most) return;
        for (var held : pieces.values().stream().filter(h -> h.used < frame - 2).sorted(Comparator.comparingLong(h -> h.used)).toList()) {
            pieces.remove(new Spot(held.step, held.x, held.z));
            size -= held.size;
            held.close();
            if (size <= most * 9 / 10) return;
        }
    }
    /** The pieces that reach into this view. As long as nobody knows how high a piece is, it could be as high as anything. */
    private List<Spot> seen(View view, int step) {
        double west = 1e9, east = -1e9, north = 1e9, south = -1e9;
        for (int i = 0; i < 8; i++) {
            var at = view.ground((i & 1) * view.width(), (i >> 1 & 1) * view.height(), i < 4 ? -64 : 320);
            west = Math.min(west, at[0]); east = Math.max(east, at[0]); north = Math.min(north, at[1]); south = Math.max(south, at[1]);
        }
        int side = side(step);
        int x0 = Math.floorDiv((int) Math.max(west, World.WEST - 32), side), x1 = Math.floorDiv((int) Math.min(east, World.EAST + 32), side), z0 = Math.floorDiv((int) Math.max(north, World.NORTH - 32), side), z1 = Math.floorDiv((int) Math.min(south, World.SOUTH + 32), side);
        var all = new ArrayList<Spot>();
        double half = side / 2.0 * (Math.abs(Math.cos(view.yaw())) + Math.abs(Math.sin(view.yaw()))) * view.scale(), flat = Math.sin(view.tilt()), up = Math.cos(view.tilt()) * view.scale();
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            double mx = (x + 0.5) * side, mz = (z + 0.5) * side, left = view.left(mx, mz);
            if (left + half < 0 || left - half > view.width()) continue;
            var spot = new Spot(step, x, z);
            var held = pieces.get(spot);
            int low = held == null ? 0 : held.low, high = held == null ? 260 : held.high;
            double top = view.top(mx, view.base(), mz);
            if (top + half * flat - (low - view.base()) * up >= 0 && top - half * flat - (high - view.base()) * up <= view.height()) all.add(spot);
        }
        return all;
    }
    /** Draws the view over the whole screen. How much of the leaves is left goes from 0 to 1. */
    void draw(GuiGraphicsExtractor g, View view, float leaves, int shade) {
        int times = slow == 0 && !simple() && view.width() * (long) view.height() * 4 <= 9_500_000L ? 2 : 1;
        var next = new Drawn(view, leaves, times, shown, changes);
        if (!next.equals(drawn)) {
            try { render(view, leaves, times); drawn = next; }
            catch (RuntimeException e) { give(e); return; }
        }
        Shade.scene(g, colorView, fading(leaves) ? veilView : null, view.width(), view.height(), shade);
    }
    private boolean warm;
    /** Call this before the first drawing. */
    void warm(GuiGraphicsExtractor g) {
        if (warm || unable || !Programs.ready()) return;
        warm = true;
        try { Shade.warm(g, skins.view()); } catch (RuntimeException e) { give(e); }
    }
    /** Whether the leaves get their own picture. */
    private boolean fading(float leaves) { return shown == APART || shown == 0 && leaves < 1; }
    private void render(View view, float leaves, int times) {
        var device = RenderSystem.getDevice();
        int width = view.width() * times, height = view.height() * times;
        if (color == null || color.getWidth(0) != width || color.getHeight(0) != height) {
            drop();
            color = device.createTexture(() -> "ExileUtilities map in 3D", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            depth = device.createTexture(() -> "ExileUtilities map depth", GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, width, height, 1, 1);
            colorView = device.createTextureView(color);
            depthView = device.createTextureView(depth);
        }
        boolean fading = fading(leaves);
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
            four(view.scale() * (times == 1 ? 1 : 1.5), 0.10 / up, leaves, blocks(shown));
            for (int tint : waters) numbers.putInt(tint);
        }
        var encoder = device.createCommandEncoder();
        if (!list.isEmpty()) encoder.writeToBuffer(places.slice(0, (long) list.size() * STEP), numbers.position(0).limit(list.size() * STEP));
        var skin = skins.view();
        var index = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var quads = index.getBuffer(Math.max(1, most) * 6);
        int out = World.OUTSIDE;
        time(encoder, 0);
        try (var pass = encoder.createRenderPass(() -> "ExileUtilities map", PASS, colorView, Optional.of(new Vector4f((out & 255) / 255F, (out >> 8 & 255) / 255F, (out >> 16 & 255) / 255F, 1)), depthView, OptionalDouble.of(0))) {
            pass.setIndexBuffer(quads, index.type());
            int north = Carver.SIDES + (dz > 0 ? 1 : 2), west = Carver.SIDES + (dx > 0 ? 3 : 4);
            all(pass, shown == 0 ? SIDES : COARSE, skin, list, false, Carver.SIDES, north, west);
            if (shown == 0) {
                all(pass, LOOSE, skin, list, false, Carver.LOOSE);
                all(pass, CLEAR, skin, list, true, fading ? new int[]{Carver.CLEAR} : new int[]{Carver.CLEAR, Carver.FADING});
                if (!fading) all(pass, CLEAR_CUBES, skin, list, true, Carver.LEAVES);
            }
        }
        if (fading) try (var pass = encoder.createRenderPass(() -> "ExileUtilities map leaves", PASS, veilView, Optional.of(new Vector4f(0, 0, 0, 0)), depthView, OptionalDouble.empty())) {
            pass.setIndexBuffer(quads, index.type());
            all(pass, shown == 0 ? LEAVES_CUBES : LEAVES_COARSE, skin, list, false, Carver.LEAVES);
            if (shown == 0) all(pass, LEAVES, skin, list, false, Carver.FADING);
        }
        time(encoder, 1);
    }
    private void four(double a, double b, double c, double d) { numbers.putFloat((float) a).putFloat((float) b).putFloat((float) c).putFloat((float) d); }
    /** Draws these kinds of shapes from all pieces, and those furthest away first when it goes back. */
    private void all(RenderPass pass, RenderPipeline pipeline, GpuTextureView skin, List<Held> list, boolean back, int... kinds) {
        pass.setPipeline(Programs.of(pipeline));
        pass.setUniform("Skins", skin, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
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
        size = 0;
        changes++;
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
        if (clock != null) clock.close();
        clock = null;
    }
    /**
     * How long the graphics card takes. When the game gets slow because of that, it has less to do: first fewer pixels, and then no single blocks.
     * The time alone says nothing, because a graphics card with little work slows itself down.
     */
    private static final double TOO_LONG = Double.parseDouble(System.getProperty("exiles.toolong", "22"));
    private double pace;
    private long before;
    private com.mojang.renderpearl.api.commands.GpuQueryPool clock;
    private int tick, slow, late;
    private double spent, longest;
    private int times;
    private void time(com.mojang.renderpearl.api.commands.CommandEncoder encoder, int end) {
        var device = RenderSystem.getDevice();
        if (clock == null) clock = device.createTimestampQueryPool(16);
        if (end == 0) {
            tick = (tick + 1) % 8;
            var from = clock.getValue(tick * 2);
            var to = clock.getValue(tick * 2 + 1);
            if (from.isPresent() && to.isPresent() && to.getAsLong() > from.getAsLong()) { double ms = (to.getAsLong() - from.getAsLong()) * device.getDeviceInfo().timestampPeriod() / 1e6; spent += ms; longest = Math.max(longest, ms); times++; late = pace > TOO_LONG && ms > pace * 0.55 ? late + 1 : 0; if (late > 6 && slow < 2) { slow++; late = 0; } }
            long now = System.nanoTime();
            double passed = (now - before) / 1e6;
            before = now;
            if (passed < 500) pace += (passed - pace) * 0.1;
        }
        encoder.writeTimestamp(clock, tick * 2 + end);
    }
    String timed() { var all = String.format(java.util.Locale.ROOT, "graphics card %.2f ms, longest %.2f ms, %d times, step %d, slow %d", spent / Math.max(1, times), longest, times, shown, slow); spent = longest = times = 0; return all; }
    /** For the tests: pieces, megabytes and pieces under way. */
    String state() {
        var kinds = new long[Carver.KINDS];
        for (var held : pieces.values()) for (int i = 0; i < kinds.length; i++) kinds[i] += quads(held, i);
        return java.util.Arrays.toString(kinds) + " needs " + (pieces.values().stream().filter(h -> h.used >= frame).mapToLong(h -> h.size).sum() >> 20) + " MB, " + pieces.size() + " pieces, " + (size >> 20) + " MB, " + making.size() + " under way";
    }
}