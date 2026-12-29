package exiles.timers.mixin;

import exiles.pins.TimerSpot;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts the lines of text beside the minimap. Only the timer position depends on it, so it may be missing. */
@Mixin(targets = "xaero.hud.minimap.info.render.compile.InfoDisplayCompiler", remap = false)
abstract class XaeroInfoLines {
    @Inject(method = "compile", at = @At("RETURN"), require = 0)
    private void countExilesLines(CallbackInfoReturnable<List<?>> result) {
        TimerSpot.addLines(result.getReturnValue().size());
    }
}
