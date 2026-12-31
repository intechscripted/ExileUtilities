package exiles.timers.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets the map draw all of its squares at once. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiInside {
    @Accessor("guiRenderState") GuiRenderState exilesState();
}