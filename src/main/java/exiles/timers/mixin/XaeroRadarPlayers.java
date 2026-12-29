package exiles.timers.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every radar dot, icon and name on the minimap and the World Map comes from these lists. */
@Mixin(targets = "xaero.hud.minimap.radar.state.RadarList", remap = false)
abstract class XaeroRadarPlayers {
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void lockPlayerMarkers(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (entity instanceof Player && entity != Minecraft.getInstance().player) result.setReturnValue(false);
    }
}
