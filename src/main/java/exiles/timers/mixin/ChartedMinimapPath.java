package exiles.timers.mixin;

import com.charted.config.ChartedConfig;
import com.voxelsprout.common.ui.Gfx;
import exiles.paths.ChartedPath;
import exiles.paths.MapLine;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the path in Charted's minimap, below its marks. */
@Mixin(targets = "com.charted.client.minimap.Minimap", remap = false)
abstract class ChartedMinimapPath {
    @Shadow private static int size;
    @Shadow private static double markX;
    @Shadow private static double markY;
    @Shadow private static double markZ;
    @Shadow private static double[] markOffset(double x, double y, double z) { throw new AssertionError(); }

    @Inject(method = "drawMarks", at = @At("HEAD"))
    private static void path(Gfx g, Font font, LocalPlayer player, ChartedConfig config, int x, int y, Vector2f centre, CallbackInfo result) {
        if (MapLine.hidden()) return;
        ChartedPath.draw(g, (px, py, pz) -> {
            var at = markOffset(px - markX, py - markY, pz - markZ);
            at[0] += centre.x;
            at[1] += centre.y;
            return at;
        }, new MapLine.Frame(centre.x - size / 2.0 + 1, centre.y - size / 2.0 + 1, centre.x + size / 2.0 - 1, centre.y + size / 2.0 - 1), 1.5);
    }
}
