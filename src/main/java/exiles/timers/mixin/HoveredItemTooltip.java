package exiles.timers.mixin;

import exiles.pages.ItemWiki;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
abstract class HoveredItemTooltip {
    @Inject(method="item(Lnet/minecraft/world/item/ItemStack;III)V",at=@At("HEAD"))
    private void exilesUnlockRow(ItemStack stack,int x,int y,int seed,CallbackInfo ci){
        ItemWiki.unlockRow((GuiGraphicsExtractor)(Object)this,stack,x,y);
    }
    @Inject(method="setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",at=@At("HEAD"))
    private void exilesItem(Font font,ItemStack stack,int x,int y,CallbackInfo ci){ItemWiki.directTooltip(stack,x,y);}
    @Inject(method="setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;II)V",at=@At("HEAD"))
    private void exilesPositionedItem(Font font,ItemStack stack,ClientTooltipPositioner position,int x,int y,CallbackInfo ci){ItemWiki.directTooltip(stack,x,y);}
}
