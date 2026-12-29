package exiles.timers.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Hides the mouse from the slots that the item panel covers. */
@Mixin(GuiGraphicsExtractor.class)
public interface MouseShade {
    @Accessor("mouseSuppressed") void exilesShade(boolean value);
}
