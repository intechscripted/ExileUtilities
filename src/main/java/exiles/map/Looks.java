package exiles.map;

import exiles.timers.mixin.SpriteImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.joml.Vector3f;

/** How each block state looks: the models and textures that the game uses right now, ready for the map in 3D. Any thread may ask. */
final class Looks {
    /** Colours that depend on the place. The first four are the tints of a chunk. */
    static final int GRASS = 0, FOLIAGE = 1, DRY = 2, WATER = 3, PLAIN = 4;

    /** A texture and smaller versions of it. Colours are alpha, red, green and blue, already multiplied by the alpha. */
    record Texture(int width, int height, int[][] sizes) {}
    /**
     * A flat piece of a block: a corner, its two sides (divided by their length squared) and its normal.
     * The texture starts at u and v and grows along the first side by ua and va, and along the second by ub and vb.
     */
    record Quad(float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz, float far,
                Texture texture, float u, float v, float ua, float va, float ub, float vb, int tint, int color, float shade) {}
    /**
     * One block state. A full block has faces for each direction. Anything else has loose parts.
     * Nothing can be seen through a solid one. Clear ones, such as glass, hide the faces between each other.
     */
    record Look(boolean empty, boolean solid, boolean clear, boolean wet, Block block, Quad[][] faces, Quad[] parts) {}
    /** What a tree is made of besides its wood. */
    static boolean leaf(Look look) { return look.block instanceof net.minecraft.world.level.block.LeavesBlock; }
    /** What grows or lies on top of a tree, such as grass, ferns, flowers and snow. */
    static boolean growth(Look look) {
        return look.faces == null && !look.empty && (look.block instanceof net.minecraft.world.level.block.VegetationBlock || look.block == Blocks.SNOW || look.block instanceof net.minecraft.world.level.block.VineBlock
                || look.block instanceof net.minecraft.world.level.block.CarpetBlock || look.block instanceof net.minecraft.world.level.block.AbstractCandleBlock);
    }
    static final Look NOTHING = new Look(true, false, false, false, Blocks.AIR, null, new Quad[0]);
    @FunctionalInterface interface Source { Look of(int id); }

    private final Minecraft mc;
    private final Map<SpriteContents, Texture> textures = new IdentityHashMap<>();
    private volatile Look[] looks = new Look[1 << 15];
    /** The surface of still water. */
    final Quad water;

    Looks(Minecraft mc) {
        this.mc = mc;
        var sprite = mc.getModelManager().getFluidStateModelSet().get(Fluids.WATER.defaultFluidState()).stillMaterial().sprite();
        water = side(Direction.UP, 0, 0, 0, 1, 1, 1, texture(sprite), WATER, 0xFFFFFF);
    }

    Look of(int id) {
        var all = looks;
        if (id < all.length && all[id] != null) return all[id];
        return make(id);
    }
    private synchronized Look make(int id) {
        if (id >= looks.length) looks = Arrays.copyOf(looks, Math.max(id + 1, looks.length * 2));
        if (looks[id] != null) return looks[id];
        Look look;
        // The game may throw its textures away at any moment when it loads new ones.
        try { look = work(Block.stateById(id)); } catch (RuntimeException e) { look = NOTHING; }
        return looks[id] = look;
    }

    private Look work(BlockState state) {
        if (state.isAir() || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT) || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.MOVING_PISTON)) return NOTHING;
        var fluid = state.getFluidState();
        boolean wet = fluid.is(FluidTags.WATER);
        if (state.getRenderShape() == RenderShape.INVISIBLE && !fluid.isEmpty()) {
            if (wet) return new Look(false, false, true, true, state.getBlock(), null, new Quad[0]);
            var texture = texture(mc.getModelManager().getFluidStateModelSet().get(fluid).stillMaterial().sprite());
            var faces = new Quad[6][];
            for (var side : Direction.values()) faces[side.ordinal()] = new Quad[]{side(side, 0, 0, 0, 1, 1, 1, texture, PLAIN, 0xFFFFFF)};
            return new Look(false, true, false, false, state.getBlock(), faces, null);
        }
        var parts = new ArrayList<BlockStateModelPart>();
        var model = mc.getModelManager().getBlockStateModelSet().get(state);
        if (state.getRenderShape() != RenderShape.INVISIBLE) model.collectParts(RandomSource.create(42), parts);
        var faces = new Quad[6][];
        var loose = new ArrayList<Quad>();
        boolean full = !parts.isEmpty();
        for (var side : Direction.values()) {
            var found = new ArrayList<Quad>();
            boolean covers = false;
            for (var part : parts) for (var quad : part.getQuads(side)) { covers |= covers(quad, side); add(found, state, quad); }
            faces[side.ordinal()] = found.toArray(Quad[]::new);
            full &= covers;
            loose.addAll(found);
        }
        for (var part : parts) for (var quad : part.getQuads(null)) { full = false; add(loose, state, quad); }
        if (loose.isEmpty()) {
            // Chests, beds and signs have no model of this kind. Their outline is close enough.
            var texture = texture(model.particleMaterial().sprite());
            for (var box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) for (var side : Direction.values())
                loose.add(side(side, (float) box.minX, (float) box.minY, (float) box.minZ, (float) box.maxX, (float) box.maxY, (float) box.maxZ, texture, PLAIN, 0xFFFFFF));
            if (loose.isEmpty()) return NOTHING;
        }
        if (!full) return new Look(false, false, false, wet, state.getBlock(), null, loose.toArray(Quad[]::new));
        boolean solid = state.isSolidRender();
        return new Look(false, solid, !solid && !(state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock), wet, state.getBlock(), faces, null);
    }

    private static boolean covers(BakedQuad quad, Direction side) {
        float lowX = 9, lowY = 9, lowZ = 9, highX = -9, highY = -9, highZ = -9;
        for (int i = 0; i < 4; i++) {
            var p = quad.position(i);
            lowX = Math.min(lowX, p.x()); lowY = Math.min(lowY, p.y()); lowZ = Math.min(lowZ, p.z());
            highX = Math.max(highX, p.x()); highY = Math.max(highY, p.y()); highZ = Math.max(highZ, p.z());
        }
        float at = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        return switch (side.getAxis()) {
            case X -> close(lowX, at) && close(highX, at) && close(lowY, 0) && close(highY, 1) && close(lowZ, 0) && close(highZ, 1);
            case Y -> close(lowY, at) && close(highY, at) && close(lowX, 0) && close(highX, 1) && close(lowZ, 0) && close(highZ, 1);
            case Z -> close(lowZ, at) && close(highZ, at) && close(lowY, 0) && close(highY, 1) && close(lowX, 0) && close(highX, 1);
        };
    }
    private static boolean close(float a, float b) { return Math.abs(a - b) < 0.002F; }

    private void add(List<Quad> to, BlockState state, BakedQuad quad) {
        var sprite = quad.materialInfo().sprite();
        int tint = PLAIN, color = 0xFFFFFF, index = quad.materialInfo().tintIndex();
        var source = index < 0 ? null : mc.getBlockColors().getTintSource(state, index);
        if (source != null) {
            color = source.colorInWorld(state, PROBE, BlockPos.ZERO) & 0xFFFFFF;
            for (int i = 0; i < 4; i++) if (color == PROBE.marks[i]) tint = i;
        }
        float width = sprite.getU1() - sprite.getU0(), height = sprite.getV1() - sprite.getV0();
        var uv = new float[8];
        for (int i = 0; i < 4; i++) {
            uv[i * 2] = (UVPair.unpackU(quad.packedUV(i)) - sprite.getU0()) / width;
            uv[i * 2 + 1] = (UVPair.unpackV(quad.packedUV(i)) - sprite.getV0()) / height;
        }
        var made = quad(new Vector3f(quad.position(0)), new Vector3f(quad.position(1)), new Vector3f(quad.position(3)), uv[0], uv[1], uv[2], uv[3], uv[6], uv[7], texture(sprite), tint, color);
        if (made != null) to.add(made);
    }
    /** From a corner and the two corners next to it, or null when it has no area. */
    static Quad quad(Vector3f p, Vector3f a, Vector3f b, float u, float v, float u1, float v1, float u2, float v2, Texture texture, int tint, int color) {
        a.sub(p);
        b.sub(p);
        var n = new Vector3f(a).cross(b);
        if (n.lengthSquared() < 1e-9F) return null;
        n.normalize();
        // Sides are darker than tops, as in the game.
        float shade = n.x * n.x * 0.64F + n.z * n.z * 0.82F + n.y * n.y * (n.y > 0 ? 1 : 0.5F);
        a.div(a.lengthSquared());
        b.div(b.lengthSquared());
        return new Quad(p.x, p.y, p.z, a.x, a.y, a.z, b.x, b.y, b.z, n.x, n.y, n.z, n.dot(p), texture, u, v, u1 - u, v1 - v, u2 - u, v2 - v, tint, color, shade);
    }
    /** One side of a box, with the texture laid over the whole block. */
    static Quad side(Direction side, float x0, float y0, float z0, float x1, float y1, float z1, Texture texture, int tint, int color) {
        return switch (side) {
            case UP -> quad(new Vector3f(x0, y1, z0), new Vector3f(x0, y1, z1), new Vector3f(x1, y1, z0), x0, z0, x0, z1, x1, z0, texture, tint, color);
            case DOWN -> quad(new Vector3f(x0, y0, z1), new Vector3f(x0, y0, z0), new Vector3f(x1, y0, z1), x0, z1, x0, z0, x1, z1, texture, tint, color);
            case NORTH -> quad(new Vector3f(x1, y1, z0), new Vector3f(x1, y0, z0), new Vector3f(x0, y1, z0), 1 - x1, 1 - y1, 1 - x1, 1 - y0, 1 - x0, 1 - y1, texture, tint, color);
            case SOUTH -> quad(new Vector3f(x0, y1, z1), new Vector3f(x0, y0, z1), new Vector3f(x1, y1, z1), x0, 1 - y1, x0, 1 - y0, x1, 1 - y1, texture, tint, color);
            case WEST -> quad(new Vector3f(x0, y1, z0), new Vector3f(x0, y0, z0), new Vector3f(x0, y1, z1), z0, 1 - y1, z0, 1 - y0, z1, 1 - y1, texture, tint, color);
            case EAST -> quad(new Vector3f(x1, y1, z1), new Vector3f(x1, y0, z1), new Vector3f(x1, y1, z0), 1 - z1, 1 - y1, 1 - z1, 1 - y0, 1 - z0, 1 - y1, texture, tint, color);
        };
    }

    private synchronized Texture texture(TextureAtlasSprite sprite) {
        return textures.computeIfAbsent(sprite.contents(), contents -> {
            var image = ((SpriteImage) contents).exilesImage();
            int width = contents.width(), height = contents.height();
            var pixels = new int[width * height];
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) pixels[y * width + x] = image.getPixel(x, y);
            return texture(width, height, pixels);
        });
    }
    static Texture texture(int width, int height, int[] argb) {
        var sizes = new ArrayList<int[]>();
        var now = new int[argb.length];
        for (int i = 0; i < now.length; i++) {
            int p = argb[i], a = p >>> 24;
            now[i] = a << 24 | (p >> 16 & 255) * a / 255 << 16 | (p >> 8 & 255) * a / 255 << 8 | (p & 255) * a / 255;
        }
        sizes.add(now);
        for (int w = width, h = height; w > 1 && h > 1 && (w & 1) == 0 && (h & 1) == 0; ) {
            var next = new int[w / 2 * (h / 2)];
            for (int y = 0; y < h / 2; y++) for (int x = 0; x < w / 2; x++) {
                int at = 2 * y * w + 2 * x, a = 0, r = 0, g = 0, b = 0;
                for (int i = 0; i < 4; i++) { int p = now[at + (i & 1) + (i >> 1) * w]; a += p >>> 24; r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
                next[y * (w / 2) + x] = (a + 2) / 4 << 24 | (r + 2) / 4 << 16 | (g + 2) / 4 << 8 | (b + 2) / 4;
            }
            w /= 2;
            h /= 2;
            sizes.add(now = next);
        }
        return new Texture(width, height, sizes.toArray(int[][]::new));
    }

    /** Answers every question about a colour of the biome with a mark, which shows where the colour of a block comes from. */
    private static final class Probe implements BlockAndTintGetter {
        final int[] marks = {0x010203, 0x040506, 0x070809, 0x0A0B0C};
        @Override public int getBlockTint(BlockPos pos, ColorResolver by) {
            return 0xFF000000 | marks[by == BiomeColors.GRASS_COLOR_RESOLVER ? GRASS : by == BiomeColors.FOLIAGE_COLOR_RESOLVER ? FOLIAGE : by == BiomeColors.DRY_FOLIAGE_COLOR_RESOLVER ? DRY : WATER];
        }
        @Override public CardinalLighting cardinalLighting() { return EMPTY.cardinalLighting(); }
        @Override public LevelLightEngine getLightEngine() { return EMPTY.getLightEngine(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return EMPTY.getBlockState(pos); }
        @Override public FluidState getFluidState(BlockPos pos) { return EMPTY.getFluidState(pos); }
        @Override public int getHeight() { return EMPTY.getHeight(); }
        @Override public int getMinY() { return EMPTY.getMinY(); }
    }
    private static final Probe PROBE = new Probe();
}
