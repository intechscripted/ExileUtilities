package exiles.timers.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.charted.client.gui.SettingsScreen", remap = false)
abstract class ChartedRadarSettings {
    // Charted 0.4.2's player and friend toggle bindings, in that order.
    @Inject(method = {"lambda$minimap$24", "lambda$minimap$26"}, at = @At("HEAD"), cancellable = true, require = 2)
    private static void showLockedOff(CallbackInfoReturnable<Boolean> result) {
        result.setReturnValue(false);
    }

    @Inject(method = {"lambda$minimap$25", "lambda$minimap$27"}, at = @At("HEAD"), cancellable = true, require = 2)
    private static void keepPreferences(CallbackInfo result) {
        result.cancel();
    }

    @Inject(method = "tip", at = @At("HEAD"), cancellable = true)
    private static void explainLock(String key, CallbackInfoReturnable<Component> result) {
        if ("radar_players".equals(key) || "radar_friends".equals(key)) {
            result.setReturnValue(Component.literal("Player markers are locked off by ExileUtilities."));
        }
    }
}
