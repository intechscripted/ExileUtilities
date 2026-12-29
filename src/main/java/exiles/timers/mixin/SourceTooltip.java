package exiles.timers.mixin;

import exiles.combat.CombatHud;
import exiles.items.ItemTips;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class SourceTooltip {
    @Unique
    private static boolean exilesDebugDetail(Component line,String itemId){
        if(!TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY).equals(line.getStyle().getColor())
                || !line.getSiblings().isEmpty())return false;
        var content=line.getContents();
        return content instanceof PlainTextContents literal && literal.text().equals(itemId)
            || content instanceof TranslatableContents key && key.getKey().equals("item.components");
    }
    @Inject(method="getTooltipLines",at=@At("RETURN"),cancellable=true)
    private void exilesSources(Item.TooltipContext context,Player player,TooltipFlag flags,CallbackInfoReturnable<List<Component>> result){
        if(result.getReturnValue().isEmpty() || !CombatHud.on(Minecraft.getInstance()))return;
        ItemStack stack=(ItemStack)(Object)this;
        var extra=ItemTips.lines(stack);
        if(extra.isEmpty() && !flags.isAdvanced())return;
        var lines=new ArrayList<>(result.getReturnValue());
        if(flags.isAdvanced()){
            String itemId=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            lines.removeIf(line->exilesDebugDetail(line,itemId));
        }
        lines.addAll(extra);
        result.setReturnValue(lines);
    }
}
