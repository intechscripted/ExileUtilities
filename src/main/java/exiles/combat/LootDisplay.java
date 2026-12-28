package exiles.combat;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class LootDisplay {
    private static final Map<Integer,List<Component>> tooltipCache=new HashMap<>();
    private static int cachedWidth;
    private static net.minecraft.locale.Language cachedLanguage;
    private static final FontDescription COLUMN_SPACE=new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("exiles_utilities","column_space"));
    private static final int COLUMN_GAP=10;
    public static List<Component> sources(ItemStack stack){
        var mc=Minecraft.getInstance();
        if(mc==null || !CombatHud.on(mc) || !TipVisibility.SOURCES.visible(mc))return List.of();
        Integer item=sourceItem(stack);
        if(item==null)return List.of();
        int width=Math.clamp(mc.getWindow().getGuiScaledWidth()-32,64,430);
        var language=net.minecraft.locale.Language.getInstance();
        if(width!=cachedWidth || language!=cachedLanguage){
            tooltipCache.clear();
            cachedWidth=width;
            cachedLanguage=language;
        }
        return tooltipCache.computeIfAbsent(item,i->sourceLines(i,width,mc.font::width));
    }
    static Integer sourceItem(ItemStack stack){
        Integer item=wikiItem(stack);
        return item==null || LootBook.SOURCES.get(item).isEmpty()?null:item;
    }
    public static String wikiSlug(ItemStack stack){
        Integer item=wikiItem(stack);
        return item==null?null:LootBook.DATA.items().get(item).id();
    }
    public static String wikiSlug(String name){
        var item=LootBook.BY_NAME.get(CombatStats.clean(name));
        return item==null?null:LootBook.DATA.items().get(item).id();
    }
    private static Integer wikiItem(ItemStack stack){
        var model=stack.get(DataComponents.ITEM_MODEL);
        Integer item=model!=null && model.getNamespace().equals("nexo")?LootBook.BY_MODEL.get(model.getPath()):null;
        if(item==null)item=LootBook.BY_NAME.get(CombatStats.clean(stack.getHoverName().getString()));
        return item;
    }
    static List<Component> sourceLines(int item,int width,java.util.function.ToIntFunction<String> measure){
        var sources=LootBook.SOURCES.get(item);
        var lines=new ArrayList<Component>();
        lines.add(Component.literal("Dropped by "+sources.size()+(sources.size()==1?" mob":" mobs")).withColor(0x86DACE));
        int count=sources.size();
        if(count==0)return List.of();
        String[] names=new String[count];
        int[] lengths=new int[count];
        for(int i=0;i<count;i++){
            names[i]=LootBook.DATA.mobs().get(sources.get(i).mob()).name();
            lengths[i]=measure.applyAsInt(names[i]);
        }
        int columns=count<=4?1:Math.max(2,Math.ceilDiv(count,8));
        int rows;
        int[] columnWidths;
        while(true){
            rows=Math.ceilDiv(count,columns);
            columnWidths=new int[Math.ceilDiv(count,rows)];
            for(int i=0;i<count;i++){
                int col=i/rows;
                columnWidths[col]=Math.max(columnWidths[col],lengths[i]);
            }
            int needed=Arrays.stream(columnWidths).sum()+(columnWidths.length-1)*COLUMN_GAP;
            if(needed<=width || columns==1)break;
            columns--;
        }
        for(int r=0;r<rows;r++){
            var row=Component.empty();
            for(int i=r;i<count;i+=rows){
                row.append(Component.literal(names[i]).withColor(LootBook.COLORS[sources.get(i).tier()]));
                if(i+rows<count){
                    int padding=columnWidths[i/rows]-lengths[i]+COLUMN_GAP;
                    row.append(Component.literal(" ".repeat(padding)).withStyle(s->s.withFont(COLUMN_SPACE)));
                }
            }
            lines.add(row);
        }
        lines.add(Component.literal("\u00a0"));
        return List.copyOf(lines);
    }
}
