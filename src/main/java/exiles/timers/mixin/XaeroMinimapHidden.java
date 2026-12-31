package exiles.timers.mixin;

import exiles.pins.MapSupport;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.module.MinimapRenderer;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.render.module.ModuleRenderContext;

/** Hides Xaero's minimap on Exiles while the player uses ours. Its own settings stay as they are. */
@Mixin(value = MinimapRenderer.class, remap = false)
abstract class XaeroMinimapHidden {
    @Inject(method = "render(Lxaero/hud/minimap/module/MinimapSession;Lxaero/hud/render/module/ModuleRenderContext;Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void hide(MinimapSession session, ModuleRenderContext context, GuiGraphicsExtractor graphics, float partial, CallbackInfo result) {
        if (MapSupport.replaces()) result.cancel();
    }
}
