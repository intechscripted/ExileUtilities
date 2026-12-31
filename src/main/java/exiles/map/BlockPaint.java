package exiles.map;

import exiles.timers.mixin.SpriteImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Turns a loaded chunk into heights and colours, with the average colours of the textures in use. */
final class BlockPaint {
    private static final int UNSEEN = 0, THIN = 1, SOLID = 2, LOW = 3, LEAVES = 4, WATER = 5, LAVA = 6, LAVA_COLOR = 0xD96415, ROCK = 0x14191D, LOG = 0x4A3A26;
    /** What is known about one block state. A tint below 0 means that the colour is final. */
    private record Look(int kind, int top, int side, int topTint, int sideTint) {}
    private static final Look NOTHING = new Look(UNSEEN, 0, 0, -1, -1);
    private static final Map<SpriteContents, Integer> averages = new IdentityHashMap<>();
    private static Look[] looks = new Look[4096];
    private static Object models;

    private BlockPaint() {}

    /** The server's textures arrive after joining. Returns true once each time the colours are out of date. */
    static boolean outdated(Minecraft mc) {
        var now = mc.getModelManager().getBlockStateModelSet();
        if (now == models) return false;
        boolean first = models == null;
        models = now;
        averages.clear();
        Arrays.fill(looks, null);
        return !first;
    }

    /** What is below the ceiling, for a view of caves. */
    static Terrain.Chunk read(Minecraft mc, ClientLevel level, LevelChunk chunk, int ceiling) {
        var sections = chunk.getSections();
        int cx = chunk.getPos().x(), cz = chunk.getPos().z(), minY = chunk.getMinY();
        var result = new Terrain.Chunk(cx, cz);
        var pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int at = z << 4 | x, y = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), ceiling), water = Terrain.NONE;
            Look thin = null;
            int thinColor = 0;
            boolean start = true;
            for (; y >= minY; y--) {
                var section = sections[y - minY >> 4];
                if (section.hasOnlyAir()) { y = minY + (y - minY >> 4 << 4); start = false; continue; }
                var state = section.getBlockState(x, y & 15, z);
                var look = look(mc, state);
                if (look.kind == UNSEEN) { start = false; continue; }
                pos.set((cx << 4) + x, y, (cz << 4) + z);
                if (start && look.kind == SOLID) {
                    result.height()[at] = (short) (y + 1);
                    result.top()[at] = result.wall()[at] = Terrain.pack(ROCK);
                    break;
                }
                start = false;
                if (look.kind == THIN) {
                    if (thin == null && water == Terrain.NONE) { thin = look; thinColor = tinted(mc, level, state, pos, look.top, look.topTint); }
                    continue;
                }
                if (look.kind == WATER) {
                    if (water == Terrain.NONE) water = y;
                    if (water - y < 12) continue;
                }
                int color = look.kind == WATER ? 0x20303A : tinted(mc, level, state, pos, look.top, look.topTint), wall = tinted(mc, level, state, pos, look.side, look.sideTint);
                if (water != Terrain.NONE) {
                    int depth = water - y;
                    pos.setY(water);
                    color = mix(color, scaled(BiomeColors.getAverageWaterColor(level, pos) & 0xFFFFFF, 0.86F), Math.min(0.9F, 0.52F + depth * 0.05F));
                    wall = scaled(color, 0.9F);
                    y = water;
                } else if (look.kind == LEAVES) wall = mix(scaled(wall, 0.75F), LOG, 0.35F);
                else if (y > minY) {
                    // A hill of grass is mostly earth.
                    var under = sections[y - 1 - minY >> 4].getBlockState(x, y - 1 & 15, z);
                    var below = look(mc, under);
                    if (below.kind == SOLID) { pos.setY(y - 1); wall = mix(wall, tinted(mc, level, under, pos, below.side, below.sideTint), 0.5F); }
                }
                if (thin != null) color = mix(color, thinColor, 0.38F);
                result.height()[at] = (short) (look.kind == LOW ? y : y + 1);
                result.top()[at] = Terrain.pack(color);
                result.wall()[at] = Terrain.pack(wall);
                break;
            }
        }
        return result;
    }

    private static int tinted(Minecraft mc, ClientLevel level, BlockState state, BlockPos pos, int color, int tint) {
        if (tint < 0) return color;
        var source = mc.getBlockColors().getTintSource(state, tint);
        if (source == null) return color;
        int by = source.colorInWorld(state, level, pos);
        return (color >> 16 & 255) * (by >> 16 & 255) / 255 << 16 | (color >> 8 & 255) * (by >> 8 & 255) / 255 << 8 | (color & 255) * (by & 255) / 255;
    }
    static int mix(int a, int b, float part) {
        int r = Math.round((a >> 16 & 255) * (1 - part) + (b >> 16 & 255) * part), g = Math.round((a >> 8 & 255) * (1 - part) + (b >> 8 & 255) * part);
        return r << 16 | g << 8 | Math.round((a & 255) * (1 - part) + (b & 255) * part);
    }
    private static int scaled(int color, float by) { return mix(0, color, by); }

    private static Look look(Minecraft mc, BlockState state) {
        int id = Block.getId(state);
        if (id >= looks.length) looks = Arrays.copyOf(looks, Math.max(id + 1, looks.length * 2));
        var look = looks[id];
        return look != null ? look : (looks[id] = work(mc, state));
    }
    private static Look work(Minecraft mc, BlockState state) {
        if (state.isAir()) return NOTHING;
        var fluid = state.getFluidState();
        if (fluid.is(FluidTags.LAVA)) return new Look(LAVA, LAVA_COLOR, LAVA_COLOR, -1, -1);
        var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (fluid.is(FluidTags.WATER) && (shape.isEmpty() || state.getRenderShape() == RenderShape.INVISIBLE)) return new Look(WATER, 0, 0, -1, -1);
        // Barriers and light blocks are everywhere on a server like this.
        if (state.getRenderShape() == RenderShape.INVISIBLE) return NOTHING;
        var parts = new ArrayList<BlockStateModelPart>();
        mc.getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(42), parts);
        var top = quad(parts, Direction.UP);
        var side = quad(parts, Direction.NORTH);
        if (top == null) top = side;
        if (side == null) side = top;
        if (top == null) return NOTHING;
        int kind = state.is(BlockTags.LEAVES) ? LEAVES : state.is(Blocks.SNOW) ? LOW : shape.isEmpty() ? THIN : shape.max(Direction.Axis.Y) < 0.26 ? LOW : SOLID;
        return new Look(kind, average(top), average(side), top.materialInfo().tintIndex(), side.materialInfo().tintIndex());
    }
    private static BakedQuad quad(List<BlockStateModelPart> parts, Direction side) {
        BakedQuad any = null;
        for (var part : parts) {
            var quads = part.getQuads(side);
            if (!quads.isEmpty()) return quads.getFirst();
            for (var quad : part.getQuads(null)) if (quad.direction() == side) return quad; else if (any == null) any = quad;
        }
        return any;
    }
    private static int average(BakedQuad quad) {
        return averages.computeIfAbsent(quad.materialInfo().sprite().contents(), contents -> {
            var image = ((SpriteImage) contents).exilesImage();
            long r = 0, g = 0, b = 0, count = 0;
            for (int y = 0; y < contents.height(); y++) for (int x = 0; x < contents.width(); x++) {
                int p = image.getPixel(x, y);
                if (p >>> 24 < 128) continue;
                r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255;
                count++;
            }
            return count == 0 ? 0x7F7F7F : (int) (r / count) << 16 | (int) (g / count) << 8 | (int) (b / count);
        });
    }
}
