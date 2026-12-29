package exiles.timers.mixin;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerScreen.class)
public interface HoveredSlotAccess {
    @Invoker("getHoveredSlot") SlotWidget exilesHoveredSlot();
    @Accessor("leftPos") int exilesLeft();
    @Accessor("topPos") int exilesTop();
    @Accessor("imageWidth") int exilesWidth();
    @Accessor("imageHeight") int exilesHeight();
}
