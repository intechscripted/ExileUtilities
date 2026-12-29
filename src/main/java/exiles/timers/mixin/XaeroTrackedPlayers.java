package exiles.timers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Party and server-shared player positions, on both maps, in the world and in the World Map's player list. */
@Mixin(targets = {"xaero.hud.minimap.player.tracker.PlayerTrackerMinimapElementCollector",
        "xaero.map.radar.tracker.PlayerTrackerMapElementCollector"}, remap = false)
abstract class XaeroTrackedPlayers {
    @Inject(method = "updateForSystem", at = @At("HEAD"), cancellable = true)
    private void lockTrackedPlayers(CallbackInfoReturnable<Boolean> result) {
        result.setReturnValue(false);
    }
}
