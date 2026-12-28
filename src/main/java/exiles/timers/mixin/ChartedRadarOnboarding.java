package exiles.timers.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.charted.client.onboarding.ChartedOnboarding", remap = false)
abstract class ChartedRadarOnboarding {
    @Inject(method = "lambda$pages$3", at = @At("HEAD"), cancellable = true)
    private static void showLockedOff(CallbackInfoReturnable<Boolean> result) {
        result.setReturnValue(false);
    }

    @Inject(method = "lambda$pages$4", at = @At("HEAD"), cancellable = true)
    private static void keepPreference(CallbackInfo result) {
        result.cancel();
    }
}
