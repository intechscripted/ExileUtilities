package exiles.timers.mixin;

import exiles.map.MapScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The large map covers the whole screen, so the world behind it does not have to be drawn. */
@Mixin(GameRenderer.class)
abstract class BehindMap {
    @ModifyVariable(method = "extract", at = @At("HEAD"), argsOnly = true)
    private boolean exilesBehindMap(boolean world) { return world && !(Minecraft.getInstance().gui.screen() instanceof MapScreen); }
}
