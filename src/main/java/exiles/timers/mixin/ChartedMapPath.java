package exiles.timers.mixin;

import com.charted.client.map.MapManager;
import com.charted.waypoint.Waypoint;
import com.voxelsprout.common.ui.Gfx;
import exiles.paths.ChartedPath;
import exiles.paths.MapLine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Draws the path on Charted's world map, below the waypoints. */
@Mixin(targets = "com.charted.client.map.WorldMapScreen", remap = false)
abstract class ChartedMapPath {
    @Shadow private String dimension;
    @Shadow private int mapX;
    @Shadow private int mapY;
    @Shadow private int mapW;
    @Shadow private int mapH;
    @Shadow private double[] screenOf(double x, double y, double z) { throw new AssertionError(); }

    @Inject(method = "drawWaypoints", at = @At("HEAD"))
    private void path(Gfx g, int mouseX, int mouseY, CallbackInfoReturnable<Waypoint> result) {
        if (MapLine.hidden() || !dimension.equals(MapManager.currentDimension())) return;
        ChartedPath.draw(g, this::screenOf, new MapLine.Frame(mapX, mapY, mapX + mapW, mapY + mapH), 1.5);
    }
}
