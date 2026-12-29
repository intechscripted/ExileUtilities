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
        return sources(mc,sourceItem(stack));
    }
    /** The same lines for an item that is known by its wiki id. */
    public static List<Component> sources(String id){
        var mc=Minecraft.getInstance();
        Integer item=LootBook.BY_MODEL.get(id);
        return !TipVisibility.SOURCES.visible(mc) || item==null || LootBook.SOURCES.get(item).isEmpty()?List.of():sources(mc,item);
    }
    private static List<Component> sources(Minecraft mc,Integer item){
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
        return columns("Dropped by "+sources.size()+(sources.size()==1?" mob":" mobs"),
                sources.stream().map(s->LootBook.DATA.mobs().get(s.mob()).name()).toList(),
                sources.stream().map(s->LootBook.COLORS[s.tier()]).toList(),width,measure);
    }
    public record Drop(String mob,int color,String tier) {}
    /** Every mob that drops this wiki item, the most likely first. */
    public static List<Drop> drops(String id){
        Integer item=LootBook.BY_MODEL.get(id);
        if(item==null)return List.of();
        return LootBook.SOURCES.get(item).stream().map(s->new Drop(LootBook.DATA.mobs().get(s.mob()).name(),
                LootBook.COLORS[s.tier()],LootBook.TIERS[s.tier()])).toList();
    }
    /** A tooltip section: a title, then the names side by side in as many columns as they need. */
    public static List<Component> columns(String title,List<String> names,List<Integer> colors,int width,java.util.function.ToIntFunction<String> measure){
        var lines=new ArrayList<Component>();
        lines.add(Component.literal(title).withColor(0x86DACE));
        int count=names.size();
        if(count==0)return List.of();
        int[] lengths=new int[count];
        for(int i=0;i<count;i++)lengths[i]=measure.applyAsInt(names.get(i));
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
                row.append(Component.literal(names.get(i)).withColor(colors.get(i)));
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
