package exiles.timers.mixin;

import exiles.paths.ChunkReader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the path and the map when the server changes a block, so that they never have to look for changes. */
@Mixin(ClientLevel.class)
abstract class GroundChanged {
    @Inject(method = "setServerVerifiedBlockState", at = @At("TAIL"))
    private void changed(BlockPos pos, BlockState state, int flags, CallbackInfo result) {
        ChunkReader.blockChanged((ClientLevel) (Object) this, pos.getX(), pos.getZ());
    }
}
