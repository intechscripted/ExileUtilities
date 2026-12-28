package exiles.timers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.charted.client.rules.ChartedRules", remap = false)
abstract class ChartedPlayerRules {
    @Inject(method = {"allows(Ljava/lang/String;)Z", "allowsOnline(Ljava/lang/String;)Z"},
            at = @At("HEAD"), cancellable = true, require = 2)
    private static void lockPlayerMarkers(String feature, CallbackInfoReturnable<Boolean> result) {
        if ("radar_players".equals(feature) || "locator".equals(feature)) {
            result.setReturnValue(false);
        }
    }
}
