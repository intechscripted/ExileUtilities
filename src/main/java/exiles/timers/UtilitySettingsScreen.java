package exiles.timers;

import exiles.combat.CombatHud;
import exiles.combat.TipVisibility;
import exiles.pins.ChartedSupport;
import exiles.pins.MapSupport;
import exiles.pins.XaeroSupport;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import static exiles.timers.Settings.Feature.*;

public final class UtilitySettingsScreen extends Screen {
    private enum Tab {
        TIMERS("Timers"), LOOT("Loot"), PAGES("Map & wiki"), PINS("Map pins");
        final String label;
        Tab(String label){this.label=label;}
    }
    @FunctionalInterface private interface Action {void run() throws IOException;}
    private Tab tab=Tab.TIMERS;
    private boolean custom;
    private int x,y,w,half,selected;
    private String message="";
    private boolean error;
    private EditBox timerName,timerSpec;
    private String draftName="",draftSpec="";
    public UtilitySettingsScreen(){super(Component.literal("ExileUtilities"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){if(!CombatHud.on(minecraft))onClose();}

    @Override protected void init(){
        x=(width-Math.min(414,width-20))/2;w=width-2*x;half=(w-6)/2;
        y=Math.max(3,(height-222)/2);
        int tabWidth=w/4;
        for(var t:Tab.values()){
            var b=button(x+t.ordinal()*tabWidth,y+22,tabWidth-2,t.label,()->{
                tab=t;custom=false;message="";rebuildWidgets();
            });
            b.active=t!=tab || custom;
        }
        switch(tab){
            case TIMERS -> {if(custom)customTimers();else timers();}
            case LOOT -> loot();
            case PAGES -> pages();
            case PINS -> pins();
        }
        int third=(w-8)/3;
        button(x,y+198,third,"Chat & players",()->minecraft.gui.setScreen(exiles.social.SocialScreen.home(this)));
        button(x+third+4,y+198,third,"Key binds",()->minecraft.gui.setScreen(new KeyBindsScreen(this,minecraft.options)));
        button(x+2*third+8,y+198,w-2*third-8,"Done",this::onClose);
    }
    private int right(){return x+half+6;}
    private Button button(int bx,int by,int bw,String label,Action action){
        return addRenderableWidget(Button.builder(Component.literal(label),b->{
            try{action.run();}catch(IOException|IllegalArgumentException|IllegalStateException e){
                error=true;message=e.getMessage()==null?"Could not save this setting.":e.getMessage();
            }
        }).bounds(bx,by,bw,20).build());
    }
    private void refresh(String msg){message=msg;error=false;rebuildWidgets();}
    private void feature(int bx,int row,String label,Settings.Feature feature){feature(bx,row,half,label,feature);}
    private void feature(int bx,int row,int size,String label,Settings.Feature feature){
        button(bx,y+row,size,label+" · "+(Settings.active.enabled(feature)?"On":"Off"),()->{
            Settings.active.toggle(feature).save();
            if(feature==PIN_IMPORT)MapSupport.reloadImport();
            refresh(feature==SHARED_BOOK?"Waypoint storage changes after restarting Minecraft.":"");
        });
    }
    private EditBox field(int bx,int row,int size,String hint,String value){
        var field=addRenderableWidget(new EditBox(font,bx,y+row,size,20,Component.literal(hint)));
        field.setMaxLength(128);field.setHint(Component.literal(hint));field.setValue(value);return field;
    }
    private void timers(){
        feature(x,59,"Timer HUD",HUD);
        button(right(),y+59,half,"Position · "+Settings.active.position(),()->{
            var corners=Settings.CORNERS;
            Settings.active.withCorner(corners.get((corners.indexOf(Settings.active.corner())+1)%corners.size())).save();refresh("");
        });
        feature(x,84,"Lakeside Grotto",GROTTO);feature(right(),84,"Oceanic Cavern",OCEANIC);
        var warn=field(x,123,half,"0–300 or always",Settings.active.warning()<0?"always":""+Settings.active.warning());
        button(right(),y+123,half,"Save warning",()->{
            String s=warn.getValue().strip();int value=s.equalsIgnoreCase("always")?-1:number(s,0,300);
            Settings.active.withWarning(value).save();refresh("Warning saved.");
        });
        button(x,y+150,half,"Move timers…",()->minecraft.gui.setScreen(new MoveTimersScreen(this)));
        button(right(),y+150,half,"Manage custom timers…",()->{custom=true;refresh("");});
    }
    private static int number(String value,int min,int max){
        try{int n=Integer.parseInt(value.strip());if(n>=min && n<=max)return n;}catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("Enter a whole number from "+min+" to "+max+".");
    }
    private void customTimers(){
        timerName=field(x,59,half,"Timer name",draftName);
        timerSpec=field(right(),59,half,"Time or full schedule",draftSpec);
        timerName.setResponder(v->draftName=v);timerSpec.setResponder(v->draftSpec=v);
        button(x,y+96,half,"Add timer",()->{
            TimerList.custom.add(timerName.getValue().strip(),timerSpec.getValue().strip(),Instant.now());
            draftName="";draftSpec="";refresh("Timer added.");
        });
        button(right(),y+96,half,"Back to timers",()->{custom=false;refresh("");});
        try{
            var names=TimerList.custom.all().stream().map(Schedule::name).toList();
            if(names.isEmpty())return;
            selected=Math.floorMod(selected,names.size());
            String name=names.get(selected);
            button(x,y+146,half,font.plainSubstrByWidth(name,half-25)+"  ›",()->{selected++;refresh("");});
            button(right(),y+146,half,"Remove selected",()->{TimerList.custom.remove(name);refresh("Removed "+name+".");});
        }catch(IOException e){message="Could not read saved timers.";error=true;}
    }
    private void loot(){
        var sources=TipVisibility.SOURCES;
        button(x,y+59,w,"Item sources · "+sources.modeLabel(),()->{sources.cycle();refresh("");});
    }
    private void pages(){
        feature(x,59,"Map shortcut",MAP_KEY);feature(right(),59,"Wiki shortcut",WIKI_KEY);
        feature(x,84,"Item lookup key",ITEM_KEY);
        if(MapSupport.available())feature(right(),84,"Map navigation",NAVIGATE);
        else button(right(),y+84,half,"Requires a map mod",()->{}).active=false;
        feature(x,106,"Show my location",MAP_LOCATION);
        String display = Settings.active.enabled(KEEP_PAGE_FULLSCREEN) ? "As game" : "Windowed";
        button(right(),y+106,half,"Page display: "+display,()->{
            Settings.active.toggle(KEEP_PAGE_FULLSCREEN).save();
            refresh("");
        }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Choose Windowed if the map or wiki only appears when you tab out. Closing the page restores fullscreen.")));
        button(x,y+131,half,"Open world map",()->exiles.pages.PageScreen.open("worldmap"));
        button(right(),y+131,half,"Open wiki",()->exiles.pages.PageScreen.open("wiki"));
        button(x,y+156,half,"Open event guide",()->exiles.pages.PageScreen.open("wiki/events"));
        feature(right(),156,"Auction lookup key",AH_KEY);
    }
    private void pins(){
        if(!MapSupport.available())return;
        feature(x,47,"Auto-import pins",PIN_IMPORT);
        if(ChartedSupport.available())feature(right(),47,"Cross-lobby book",SHARED_BOOK);
        List<String> names=MapSupport.categories();
        for(int i=0;i<names.size();i++){
            String name=names.get(i);Boolean visible=MapSupport.categoryVisible(name);
            var b=button(i%2==0?x:right(),y+71+21*(i/2),half,name+" · "+(visible==null?"…":visible?"On":"Off"),
                    ()->{MapSupport.toggleCategory(name);refresh("");});
            b.active=visible!=null;
        }
        // Charted has its own beam switch.
        boolean beam=XaeroSupport.available();
        int size=beam?(half-2)/2:half;
        feature(right(),155,size,beam?"Arrow":"Direction arrow",GUIDE_ARROW);
        if(beam)feature(right()+half-size,155,size,"Beam",GUIDE_BEAM);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(x-6,y-3,x+w+6,y+222,0xF219242A);
        g.fill(x-6,y-3,x+w+6,y-1,0xFF66CABB);
        g.text(font,"ExileUtilities",x,y+5,0xFFF4FAF8,true);
        if(tab==Tab.TIMERS && !custom)hint(g,110,"Warning before opening · minutes or always");
        if(tab==Tab.TIMERS && custom){
            hint(g,46,"Name and timing");hint(g,82,"Examples: 45m  /  18:00  /  20m 5h 30m");hint(g,132,"Saved timers · click the name to cycle");
        }
        if(tab==Tab.LOOT)hint(g,84,"Shown / hold key (toggled) / hidden");
        if(tab==Tab.PINS && !MapSupport.available()){
            hint(g,60,"Install Xaero's Minimap or Charted 0.4.2+26.4");
            hint(g,72,"to use waypoints.");
        }
        if(tab==Tab.PINS && XaeroSupport.available() && !ChartedSupport.available())
            g.text(font,font.plainSubstrByWidth("Each group is a set in Xaero's",half),right(),y+53,0xFFB4C6C7,false);
        if(!message.isEmpty())g.text(font,font.plainSubstrByWidth(message,w),x,y+183,error?0xFFFF9990:0xFFA1DFC6,false);
        super.extractRenderState(g);
    }
    private void hint(GuiGraphicsExtractor g,int row,String text){g.text(font,text,x,y+row,0xFFB4C6C7,false);}
}
