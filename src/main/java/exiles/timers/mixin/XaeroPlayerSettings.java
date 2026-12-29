package exiles.timers.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.lib.client.config.option.value.redirect.ClientOptionValueRedirectorManager;
import xaero.hud.minimap.common.config.option.MinimapProfiledConfigOptions;

/** Shows the tracked player switches as locked off. */
@Mixin(targets = "xaero.hud.minimap.config.option.value.redirect.MinimapConfigOptionClientRedirectors", remap = false)
abstract class XaeroPlayerSettings {
    @Inject(method = "registerAll", at = @At("TAIL"))
    private static void lockPlayerSwitches(ClientOptionValueRedirectorManager manager, CallbackInfo info) {
        manager.register(MinimapProfiledConfigOptions.TRACKED_PLAYERS_ON_MINIMAP, () -> false, channel -> true, null, null,
                () -> Component.literal("Player markers are locked off by ExileUtilities."));
        manager.register(MinimapProfiledConfigOptions.TRACKED_PLAYERS_IN_WORLD, () -> false, channel -> true, null, null,
                () -> Component.literal("Player markers are locked off by ExileUtilities."));
    }
}
