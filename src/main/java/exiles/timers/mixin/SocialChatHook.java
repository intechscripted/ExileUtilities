package exiles.timers.mixin;

import exiles.social.SocialChat;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
abstract class SocialChatHook {
    @org.spongepowered.asm.mixin.Shadow private java.util.function.Predicate<GuiMessage> visibleMessageFilter;
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private List<GuiMessage> allMessages;
    @org.spongepowered.asm.mixin.Shadow private void addMessageToDisplayQueue(GuiMessage message){throw new AssertionError();}
    @Inject(method="refreshTrimmedMessages",at=@At(value="INVOKE",target="Ljava/util/List;clear()V",shift=At.Shift.AFTER))
    private void restoreHistory(CallbackInfo ci){
        var old=SocialChat.past();if(old.isEmpty())return;
        var present=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<GuiMessage,Boolean>());
        present.addAll(allMessages);
        for(var message:old)if(!present.contains(message)&&visibleMessageFilter.test(message))addMessageToDisplayQueue(message);
    }
    @Inject(method="logChatMessage",at=@At("HEAD"))
    private void receive(GuiMessage msg,CallbackInfo ci){SocialChat.receive(msg);}
    @Inject(method="addMessageToDisplayQueue",at=@At("HEAD"),cancellable=true)
    private void filter(GuiMessage msg,CallbackInfo ci){if(!SocialChat.visible(msg))ci.cancel();}
    @Redirect(method="addMessageToDisplayQueue",at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<?> decorate(GuiMessage msg,Font font,int width){return SocialChat.decorate(msg).splitLines(font,width);}
    @ModifyConstant(method="addMessageToQueue",constant=@Constant(intValue=100))
    private int historyLimit(int value){return SocialChat.limit(value);}
    /** This list holds lines. A long message takes several, and must not push older ones out. */
    @ModifyConstant(method="addMessageToDisplayQueue",constant=@Constant(intValue=100))
    private int lineLimit(int value){return SocialChat.limit(value)*4;}
    @Inject(method="deleteMessage",at=@At("HEAD"))
    private void forget(MessageSignature signature,CallbackInfo ci){SocialChat.deletion(signature);}
}
