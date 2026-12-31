package exiles.timers.mixin;

import exiles.pages.AuctionSearch;
import java.util.Optional;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.dialog.DialogAction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DialogScreen.class)
abstract class AuctionDialogAction {
    @Inject(method="runAction(Ljava/util/Optional;Lnet/minecraft/server/dialog/DialogAction;)V",
            at=@At("HEAD"), cancellable=true)
    private void exilesCheckSearchAction(Optional<ClickEvent> event, DialogAction next, CallbackInfo ci) {
        if (!AuctionSearch.permitDialogAction((DialogScreen<?>)(Object)this,event)) ci.cancel();
    }
}
