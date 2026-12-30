package exiles.paths;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

/** Turns the blocks of a loaded chunk into places to stand. */
final class GroundScan {
    /** The meaning of every block state that came up so far, plus 1. */
    private static int[] known = new int[4096];

    private GroundScan() {}

    static GroundChunk scan(LevelChunk chunk) {
        var sections = chunk.getSections();
        return GroundChunk.scan(new GroundChunk.Blocks() {
            @Override public boolean empty(int section) { return sections[section].hasOnlyAir(); }
            @Override public int at(int x, int y, int z) { return meaning(sections[y >> 4].getBlockState(x, y & 15, z)); }
        }, chunk.getHeight());
    }

    static int meaning(BlockState state) {
        int id = Block.getId(state);
        if (id >= known.length) known = Arrays.copyOf(known, Math.max(id + 1, known.length * 2));
        int found = known[id];
        if (found == 0) known[id] = found = work(state) + 1;
        return found - 1;
    }

    private static int work(BlockState state) {
        if (state.isAir()) return GroundChunk.OPEN;
        var fluid = state.getFluidState();
        if (fluid.is(FluidTags.LAVA) || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW)) return GroundChunk.HARM;
        if (state.is(BlockTags.CLIMBABLE)) return GroundChunk.CLIMB;
        // Players open wooden doors and gates. An iron door needs a button, which may be locked.
        if (state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.FENCE_GATES)) return GroundChunk.OPEN;
        boolean open = state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
        if (state.is(BlockTags.DOORS)) return open ? GroundChunk.OPEN : GroundChunk.BARRED;
        if (state.is(BlockTags.TRAPDOORS) && open) return GroundChunk.OPEN;
        if (state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.getBlock() instanceof IronBarsBlock) return GroundChunk.BARRED;
        var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) return fluid.is(FluidTags.WATER) && fluid.isSource() ? GroundChunk.SWIM : GroundChunk.OPEN;
        int bottom = (int) Math.floor(shape.min(Direction.Axis.Y) * 2 + 0.01), top = (int) Math.round(shape.max(Direction.Axis.Y) * 2);
        // A carpet or a thin plate is part of the floor below it.
        if (top <= 0) return GroundChunk.OPEN;
        return GroundChunk.solid(Math.clamp(bottom, 0, 1), Math.min(top, 3));
    }
}
