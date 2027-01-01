package exiles.pages;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.combat.CombatHud;
import exiles.combat.LootDisplay;
import exiles.timers.mixin.HoveredSlotAccess;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import net.fabricmc.fabric.api.client.keymapping.v1.*;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import exiles.timers.Settings;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

public final class ItemWiki {
    private static KeyMapping key, auctionKey;
    private static Screen directScreen, owner;
    private static ItemStack directItem;
    private static int directX,directY;
    private static PageScreen panel;
    private static String unlockId;
    private static int unlockX,unlockY;
    private static Screen unlockScreen;
    public static void register(KeyMapping.Category category){
        key=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.itemwiki",InputConstants.KEY_U,category),KeyMappingContext.IN_SCREEN);
        auctionKey=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.itemah",InputConstants.KEY_J,category),KeyMappingContext.IN_SCREEN);
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->{
            if(mc.level==null || screen instanceof PageScreen)return;
            int[] dismissedButton={-1};
            ScreenEvents.beforeExtract(screen).register((s,g)->clearDirect());
            ScreenEvents.afterExtract(screen).register((s,g)->{
                if(owner==s && panel!=null){
                    panel.width=s.width;
                    panel.height=s.height;
                    g.nextStratum();
                    panel.extractRenderState(g);
                }
            });
            ScreenEvents.remove(screen).register(s->{if(owner==s)close();if(directScreen==s)clearDirect();});
            ScreenKeyboardEvents.allowKeyPress(screen).register((s,event)->{
                if(event.key()==InputConstants.KEY_ESCAPE)AuctionSearch.cancelOnEscape(s);
                if(owner==s){
                    if(event.key()==InputConstants.KEY_ESCAPE)close();
                    return false;
                }
                if(event.repeat() || s.getFocused() instanceof net.minecraft.client.gui.components.EditBox)return true;
                if(auctionKey.matches(event))return !open(s,mc,true);
                return !key.matches(event) || !open(s,mc,false);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s,event)->{
                dismissedButton[0]=-1;
                if(owner==s){
                    dismissedButton[0]=event.button();
                    if(event.x()<s.width*.05 || event.x()>=s.width*.95 || event.y()<s.height*.05 || event.y()>=s.height*.95)close();
                    return false;
                }
                if(auctionKey.matchesMouse(event))return !open(s,mc,true);
                return !key.matchesMouse(event) || !open(s,mc,false);
            });
            ScreenKeyboardEvents.allowCharType(screen).register((s,event)->owner!=s);
            ScreenKeyboardEvents.allowKeyRelease(screen).register((s,event)->owner!=s);
            ScreenMouseEvents.allowMouseRelease(screen).register((s,event)->{
                if(dismissedButton[0]==event.button()){dismissedButton[0]=-1;return false;}
                return owner!=s;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s,x,y,h,v)->{
                if(owner==s)return false;
                clearDirect();return true;
            });
            ScreenMouseEvents.allowMouseDrag(screen).register((s,e,x,y)->owner!=s);
        });
        AuctionPanels.register();
    }

    public static void directTooltip(ItemStack item,int x,int y){
        var mc=Minecraft.getInstance();
        if(mc.gui.screen()==null || owner!=null || !CombatHud.on(mc))return;
        directScreen=mc.gui.screen();directX=x;directY=y;directItem=item;
    }
    public static void unlockRow(GuiGraphicsExtractor g,ItemStack stack,int x,int y){
        var model=stack.get(DataComponents.ITEM_MODEL);
        if(model==null || !model.getPath().equals("unlock_cards") || !model.getNamespace().equals("minebounds"))return;
        var mc=Minecraft.getInstance();
        int mx=g.mouseX(),my=g.mouseY();
        if(owner!=null || mc.gui.screen()==null || mx<0 || my<0 || !g.containsPointInScissor(mx,my))return;
        var data=stack.get(DataComponents.CUSTOM_MODEL_DATA);
        if(data==null)return;
        var cursor=new Matrix3x2f(g.pose()).invert().transformPosition(mx,my,new Vector2f());
        String id=UnlockCards.at(data.strings(),cursor.x-x,cursor.y-y);
        if(id!=null){unlockId=id;unlockScreen=mc.gui.screen();unlockX=mx;unlockY=my;}
    }
    private static void clearDirect(){directScreen=null;directItem=null;unlockScreen=null;unlockId=null;}
    public static String keyName(boolean auction){
        return KeyMappingHelper.getBoundKeyOf(auction?auctionKey:key).getDisplayName().getString();
    }
    /** True while the embedded wiki covers this screen. */
    public static boolean covers(Screen screen){return panel!=null && owner==screen;}
    /** Opens the wiki page of a known item over this screen, or searches for it in the auction house. */
    public static boolean openItem(Screen screen,Minecraft mc,String id,boolean auction){
        return auction?AuctionSearch.open(mc,WikiItems.itemName(id)):show(screen,route(id,id,""));
    }
    private static boolean open(Screen screen,Minecraft mc,boolean auction){
        if(!CombatHud.on(mc) || mc.gui.screen()!=screen || !Settings.active.enabled(auction?Settings.Feature.AH_KEY:Settings.Feature.ITEM_KEY))return false;
        String listed=exiles.items.ItemBrowser.hovered(screen);
        if(listed!=null)return openItem(screen,mc,listed,auction);
        if(unlockScreen==screen && Math.abs(mc.mouseHandler.getScaledXPos(mc.getWindow())-unlockX)<=2 &&
                Math.abs(mc.mouseHandler.getScaledYPos(mc.getWindow())-unlockY)<=2)
            return auction?AuctionSearch.open(mc,WikiItems.itemName(unlockId)):show(screen,unlockRoute(unlockId));
        ItemStack stack=hoveredStack(screen,mc);
        if(stack.isEmpty())return false;
        if(auction)return AuctionSearch.open(mc,itemName(stack),stack);
        return show(screen,route(slug(stack),stack.getHoverName().getString(),modelId(stack)));
    }
    private static String modelId(ItemStack stack){
        var model=stack.get(DataComponents.ITEM_MODEL);
        return model!=null && model.getNamespace().equals("nexo")?model.getPath():"";
    }
    private static String slug(ItemStack stack){
        String slug=WikiItems.byId(modelId(stack));
        if(slug==null)slug=LootDisplay.wikiSlug(stack);
        return slug!=null?slug:WikiItems.resolve(stack.getHoverName().getString());
    }
    /** What the auction house calls this item. The server draws the names of its items elsewhere, so their own ones can be empty. */
    static String itemName(ItemStack stack){
        String slug=slug(stack);
        return WikiItems.itemName(slug!=null?slug:stack.getHoverName().getString());
    }
    /** The item under the mouse, in a slot or in a dialog. */
    public static ItemStack hoveredStack(Screen screen,Minecraft mc){
        ItemStack stack=ItemStack.EMPTY;
        if(directScreen==screen && Math.abs(mc.mouseHandler.getScaledXPos(mc.getWindow())-directX)<=2 &&
                Math.abs(mc.mouseHandler.getScaledYPos(mc.getWindow())-directY)<=2)stack=directItem;
        if(stack.isEmpty() && screen instanceof AbstractContainerScreen<?> && screen instanceof HoveredSlotAccess access){
            var widget=access.exilesHoveredSlot();
            if(widget!=null && widget.slot().isActive())stack=widget.slot().getItem();
        }
        return stack;
    }
    private static boolean show(Screen screen,String page){
        owner=screen;
        panel=new PageScreen(page);
        panel.init(screen.width,screen.height);
        clearDirect();
        return true;
    }
    static String unlockRoute(String id){return route(WikiItems.byId(id),id.replace('_',' '),id);}
    static String namedRoute(String name){
        var slug=WikiItems.resolve(name);
        if(slug!=null)return route(slug,name,"");
        String mob=WikiItems.mobRoute(name);
        return mob!=null?mob:route(LootDisplay.wikiSlug(name),name,"");
    }
    public static void openNamed(String name){PageScreen.open(namedRoute(name));}
    static String route(String slug,String name,String model){
        if(slug!=null && slug.matches("[a-zA-Z0-9_-]+"))return "wiki/items/"+slug;
        String clean=name.replaceAll("§.","").replaceAll("[\\p{C}]+"," ").strip();
        if(clean.isBlank())clean=model.replace('_',' ');
        return "wiki/items#eu-item="+encode(clean)+"&model="+encode(model);
    }
    private static String encode(String input){
        return URLEncoder.encode(input.substring(0,Math.min(160,input.length())),StandardCharsets.UTF_8);
    }
    static boolean owns(PageScreen candidate){return panel==candidate && owner==Minecraft.getInstance().gui.screen();}
    static void tick(Minecraft mc){
        if(panel==null)return;
        if(mc.gui.screen()!=owner || !CombatHud.on(mc))close();
        else panel.tick();
    }
    static void close(){
        var old=panel;panel=null;owner=null;
        if(old!=null)old.removed();
    }
}
