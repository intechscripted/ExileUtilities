package exiles.timers.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChatScreen.class)
public interface SocialChatScreenHook {
    @Accessor("displayMode") ChatComponent.DisplayMode exilesDisplayMode();
    @Accessor("input") EditBox exilesInput();
}
