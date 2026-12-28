package exiles.timers.mixin;

import exiles.timers.Settings;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="exiles.SharedPins",remap=false)
abstract class SharedBookSetting {
    // Choose the book at startup, so changing settings cannot redirect a pending save.
    @Inject(method="isSection",at=@At("HEAD"),cancellable=true)
    private static void exilesUseLocalBook(Path directory,CallbackInfoReturnable<Boolean> result){
        if(!Settings.SHARED_AT_START)result.setReturnValue(false);
    }
}
