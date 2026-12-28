package exiles.timers.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphicsExtractor.class)
public interface ChatHoverAccess {
    @Accessor("hoveredTextStyle") void exilesClearHoveredStyle(Style style);
    @Accessor("clickableTextStyle") void exilesClearClickableStyle(Style style);
}
