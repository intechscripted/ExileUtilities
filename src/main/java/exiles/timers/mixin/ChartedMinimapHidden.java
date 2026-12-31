package exiles.timers.mixin;

import com.voxelsprout.common.ui.Gfx;
import exiles.pins.MapSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides Charted's minimap on Exiles while the player uses ours. Its own settings stay as they are. */
@Mixin(targets = "com.charted.client.minimap.Minimap", remap = false)
abstract class ChartedMinimapHidden {
    @Inject(method = "draw(Lcom/voxelsprout/common/ui/Gfx;Z)V", at = @At("HEAD"), cancellable = true)
    private static void hide(Gfx g, boolean preview, CallbackInfo result) {
        if (MapSupport.replaces()) result.cancel();
    }
}
