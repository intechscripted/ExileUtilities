package exiles.timers.mixin;
import com.mojang.authlib.GameProfile;
import exiles.social.ChatFacts;
import exiles.social.SocialChat;
import java.time.Instant;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatListener.class)
abstract class SocialSender {
    @Inject(method="showMessageToPlayer",at=@At("HEAD"))
    private void remember(ChatType.Bound type,PlayerChatMessage msg,Component display,GameProfile profile,boolean trusted,Instant time,CallbackInfoReturnable<Boolean> ci){
        if(msg.signature()!=null && msg.sender().equals(profile.id()))SocialChat.signed=new ChatFacts.Person(profile.name(),profile.id());
    }
    @Inject(method="showMessageToPlayer",at=@At("RETURN"))
    private void clear(CallbackInfoReturnable<Boolean> ci){SocialChat.signed=null;}
}
