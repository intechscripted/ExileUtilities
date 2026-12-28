package exiles.timers.mixin;
import exiles.social.ProfileNotes;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientPacketListener.class)
abstract class ProfileCommand {
    @Inject(method="sendCommand",at=@At("HEAD"))
    private void profile(String cmd,CallbackInfo ci){ProfileNotes.sent(cmd);}
}
