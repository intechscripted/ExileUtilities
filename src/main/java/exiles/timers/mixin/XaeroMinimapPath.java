package exiles.timers.mixin;

import exiles.paths.MapLine;
import exiles.paths.MinimapPath;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.hud.minimap.element.render.map.MinimapElementMapRendererHandler;
import xaero.lib.client.graphics.XaeroBufferProvider;

/** Draws the path in Xaero's Minimap, below everything that sits on the map. */
@Mixin(value = MinimapElementMapRendererHandler.class, remap = false)
abstract class XaeroMinimapPath {
    @Shadow private double ps;
    @Shadow private double pc;
    @Shadow private double zoom;
    @Shadow private float halfWView;

    @Inject(method = "beforeRender", at = @At("HEAD"))
    private void path(MinimapElementRenderInfo info, XaeroBufferProvider buffers, CallbackInfo result) {
        var level = Minecraft.getInstance().level;
        if (MapLine.hidden() || level == null || !level.dimension().equals(info.mapDimension)) return;
        var graphics = ((MinimapElementMapRendererHandler) (Object) this).getGuiGraphics();
        graphics.flush();
        double middleX = info.renderPos.x, middleZ = info.renderPos.z;
        MinimapPath.draw(graphics.pose().last(), buffers, (x, y, z) -> {
            double dx = (x - middleX) * zoom, dz = (z - middleZ) * zoom;
            return new double[]{ps * dx - pc * dz, pc * dx + ps * dz};
        }, new MapLine.Frame(-halfWView, -halfWView, halfWView, halfWView));
    }
}
