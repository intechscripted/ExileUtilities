package exiles.timers.mixin;

import com.charted.client.map.TileCache;
import com.charted.map.data.Region;
import exiles.pins.LobbyTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TileCache.class, remap = false)
abstract class ChartedIslandTiles {
    @Redirect(method = "paintRegion", at = @At(value = "INVOKE",
            target = "Lcom/charted/map/data/Region;copy()Lcom/charted/map/data/Region$Copy;"))
    private static Region.Copy hideLobbySurface(Region region, TileCache.Key key, boolean relief) {
        var copy = region.copy();
        // The history slider explicitly requests an earlier view; preserve its original input.
        return key.at() == 0 ? LobbyTerrain.currentView(copy, key.map()) : copy;
    }
}
