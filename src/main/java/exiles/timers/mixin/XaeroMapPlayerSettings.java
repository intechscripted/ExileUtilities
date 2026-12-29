package exiles.timers.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.lib.client.config.option.value.redirect.ClientOptionValueRedirectorManager;
import xaero.map.common.config.option.WorldMapProfiledConfigOptions;

/** Shows the tracked player switches as locked off. */
@Mixin(targets = "xaero.map.config.option.value.redirect.WorldMapConfigOptionClientRedirectors", remap = false)
abstract class XaeroMapPlayerSettings {
    @Inject(method = "registerAll", at = @At("TAIL"))
    private static void lockPlayerSwitches(ClientOptionValueRedirectorManager manager, CallbackInfo info) {
        manager.register(WorldMapProfiledConfigOptions.DISPLAY_TRACKED_PLAYERS, () -> false, channel -> true, null, null,
                () -> Component.literal("Player markers are locked off by ExileUtilities."));
    }
}
