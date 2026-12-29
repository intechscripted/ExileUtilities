package exiles.timers.mixin;

import exiles.pages.Reconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the server for the disconnect screen, which does not know it. */
@Mixin(ConnectScreen.class)
abstract class ServerJoined {
    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void exilesConnecting(Screen parent, Minecraft mc, ServerAddress address, ServerData server, boolean quickPlay, TransferState transfer, CallbackInfo ci) {
        Reconnect.connecting(server);
    }
}
