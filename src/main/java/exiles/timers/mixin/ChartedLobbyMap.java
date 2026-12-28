package exiles.timers.mixin;

import com.charted.client.rules.ChartedRules;
import exiles.pins.LobbyTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.charted.client.map.MapManager", remap = false)
abstract class ChartedLobbyMap {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/charted/client/rules/ChartedRules;mapsForbidden()Z"))
    private static boolean pauseLobbyMapping(Minecraft mc) {
        return ChartedRules.mapsForbidden() || LobbyTerrain.pause(mc.level);
    }

    @Inject(method = {"chunkLoaded", "snapshot"}, at = @At("HEAD"), cancellable = true, require = 2)
    private static void skipLobbyChunk(ClientLevel level, LevelChunk chunk, CallbackInfo result) {
        if (LobbyTerrain.pause(level)) result.cancel();
    }
}
