package exiles.timers.mixin;

import exiles.items.ItemBrowser;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keys such as drop and swap must not act on a slot that is hidden under the item panel. */
@Mixin(AbstractContainerScreen.class)
abstract class CoveredSlot {
    @Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
    private void exilesCovered(CallbackInfoReturnable<SlotWidget> result) {
        if (ItemBrowser.underMouse((Screen) (Object) this)) result.setReturnValue(null);
    }
}
