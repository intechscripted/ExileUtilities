package exiles.timers.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import exiles.pages.PageScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Leaves more of the graphics card to the map or wiki while it covers the game. The website map is drawn in 3D and drops frames on weak cards. */
@Mixin(FramerateLimitTracker.class)
abstract class PageFrameLimit {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void exilesBehindPage(CallbackInfoReturnable<Integer> limit) {
        if (PageScreen.showing() && limit.getReturnValue() > PageScreen.FRAMES_BEHIND) limit.setReturnValue(PageScreen.FRAMES_BEHIND);
    }
}
