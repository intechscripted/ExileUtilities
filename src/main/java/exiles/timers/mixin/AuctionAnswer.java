package exiles.timers.mixin;

import exiles.pages.AuctionDesk;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.core.Holder;
import net.minecraft.server.dialog.Dialog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the auction pages that the player did not open themselves off the screen. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class AuctionAnswer {
    @Inject(method="showDialog(Lnet/minecraft/core/Holder;Lnet/minecraft/client/gui/screens/Screen;)V", at=@At("HEAD"), cancellable=true)
    private void exilesAuctionAnswer(Holder<Dialog> dialog, Screen previous, CallbackInfo ci) {
        if (AuctionDesk.shown(dialog)) ci.cancel();
    }
}