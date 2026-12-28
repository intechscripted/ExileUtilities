package exiles.social;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.ClickEvent;
import exiles.pins.ChartedSupport;
import exiles.timers.mixin.SocialChatScreenHook;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;

public final class ChatOverlay {
    private final Minecraft mc=Minecraft.getInstance();
    private record Action(String title,Runnable run){}
    private record Tab(int x,int width,String id,String label,int color){}
    private final List<Action> actions=new ArrayList<>();
    private final List<Tab> tabs=new ArrayList<>();
    private final Map<String,Integer> tabWidths=new HashMap<>();
    private int page,displayedPage,mx,my,mw,anchorX,anchorY;
    private String menuTitle="", lastSelected="";
    static void register(){
        ScreenEvents.AFTER_INIT.register((client,screen,width,height)->{
            if(!(screen instanceof ChatScreen chat))return;
            var fields=(SocialChatScreenHook)chat;
            var overlay=new ChatOverlay();
            ScreenEvents.afterExtract(chat).register((s,g)->
                overlay.render(chat,g,fields.exilesInput().getValue().startsWith("/")));
            ScreenMouseEvents.allowMouseClick(chat).register((s,event)->
                !overlay.click(chat,event,fields.exilesDisplayMode(),fields.exilesInput().getValue()));
            ScreenKeyboardEvents.allowKeyPress(chat).register((s,event)->
                !overlay.key(event,!fields.exilesInput().getValue().isEmpty()));
        });
    }
    private void action(String name,Runnable run){actions.add(new Action(name,run));}
    public boolean key(KeyEvent key,boolean typing){
        if(!SocialChat.on())return false;
        if(!actions.isEmpty()&&key.key()==com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE){actions.clear();return true;}
        if(!typing&&SocialChat.c().tabs&&!key.repeat()){
            if(SocialChat.next.matches(key)){SocialChat.cycle(1);return true;}
            if(SocialChat.previous.matches(key)){SocialChat.cycle(-1);return true;}
        }
        return false;
    }
    private static final int ARROW_WIDTH=12, GAP=1;
    private record TabLabel(String id,String text,int width,int color){}
    private TabLabel label(String id,String name,int color){
        int count=SocialChat.unread.getOrDefault(id,0);
        String text=count>0?name+" "+Math.min(99,count):name;
        // Clearing an unread badge must not move the button under the mouse.
        int width=tabWidths.merge(id,mc.font.width(text)+8,Math::max);
        return new TabLabel(id,text,width,color);
    }
    private void layoutTabs(ChatScreen screen){
        List<TabLabel> labels=new ArrayList<>();
        labels.add(label(SocialChat.ALL,"All",0xffdddddd));
        labels.add(label(SocialChat.GENERAL,"General",0xffdddddd));
        for(var r:SocialChat.c().tabRules)if(r.enabled)labels.add(label(r.id,r.name,SocialConfig.color(r.color)));

        int available=Math.min(screen.width-4,ChatComponent.getWidth(mc.options.chatWidth().get()))-2;
        int remaining=labels.stream().mapToInt(t->t.width+GAP).sum()-GAP;
        var starts=new ArrayList<Integer>();
        int start=0;
        boolean selectionChanged=!lastSelected.equals(SocialChat.selected);
        lastSelected=SocialChat.selected;
        while(start<labels.size()){
            int left=start==0?0:ARROW_WIDTH+GAP;
            boolean next=remaining>available-left&&start+1<labels.size();
            int room=available-left-(next?ARROW_WIDTH+GAP:0);
            int end=start+1,used=labels.get(start).width;
            while(end<labels.size()&&used+GAP+labels.get(end).width<=room){
                used+=GAP+labels.get(end++).width;
            }
            if(selectionChanged&&labels.subList(start,end).stream().anyMatch(t->t.id.equals(lastSelected)))page=starts.size();
            starts.add(start);
            remaining-=used+GAP;
            start=end;
        }
        page=Math.clamp(page,0,starts.size()-1);
        displayedPage=page;
        starts.add(labels.size());
        boolean hasNext=page+2<starts.size();
        int x=2;
        if(page>0){tabs.add(new Tab(x,ARROW_WIDTH,"<","<",0xffbbbbbb));x+=ARROW_WIDTH+GAP;}
        int right=available+2-(hasNext?ARROW_WIDTH+GAP:0);
        for(var t:labels.subList(starts.get(page),starts.get(page+1))){
            int width=Math.min(t.width,right-x);
            String text=mc.font.plainSubstrByWidth(t.text,Math.max(0,width-6));
            tabs.add(new Tab(x,width,t.id,text,t.color));x+=width+GAP;
        }
        if(hasNext)tabs.add(new Tab(x,ARROW_WIDTH,">",">",0xffbbbbbb));
    }
    public void render(ChatScreen screen,GuiGraphicsExtractor g,boolean typing){
        if(!SocialChat.on())return;
        draw(screen,g,typing);
    }
    private void draw(ChatScreen screen,GuiGraphicsExtractor g,boolean typing){
        int y=screen.height-32;tabs.clear();
        if(SocialChat.c().tabs&&!typing){layoutTabs(screen);for(var t:tabs){
            boolean active=t.id.equals(SocialChat.selected),hover=g.mouseY()>=y&&g.mouseY()<y+12&&g.mouseX()>=t.x&&g.mouseX()<t.x+t.width;
            g.fill(t.x,y,t.x+t.width,y+12,hover?0xce333333:active?0xc43b3b3b:0x97000000);
            if(active)g.fill(t.x,y+11,t.x+t.width,y+12,t.color);
            g.text(mc.font,t.label,t.x+3,y+2,t.color,true);
        }}
        if(actions.isEmpty())return;
        var hover=(exiles.timers.mixin.ChatHoverAccess)(Object)g;
        hover.exilesClearHoveredStyle(null);
        hover.exilesClearClickableStyle(null);
        position(screen);g.nextStratum();g.fill(mx,my,mx+mw,my+14+12*actions.size(),0xf2212121);
        g.text(mc.font,mc.font.plainSubstrByWidth(menuTitle,mw-8),mx+4,my+3,0xffbde1dc,true);
        for(int i=0;i<actions.size();i++){int top=my+14+i*12;
            if(g.mouseX()>=mx&&g.mouseX()<mx+mw&&g.mouseY()>=top&&g.mouseY()<top+12)g.fill(mx+1,top,mx+mw-1,top+12,0xff505050);
            g.text(mc.font,actions.get(i).title,mx+4,top+2,0xffeeeeee,true);
        }
    }
    private void position(ChatScreen s){
        mw=mc.font.width(menuTitle)+8;for(var a:actions)mw=Math.max(mw,mc.font.width(a.title)+8);mw=Math.min(mw,s.width-4);
        mx=Math.clamp(anchorX,2,Math.max(2,s.width-mw-2));my=Math.clamp(anchorY,2,Math.max(2,s.height-16-12*actions.size()));
    }
    public boolean click(ChatScreen screen,MouseButtonEvent event,ChatComponent.DisplayMode mode,String draft){
        if(!SocialChat.on())return false;
        int x=(int)event.x(),y=(int)event.y();
        if(!actions.isEmpty()){
            position(screen);int index=(y-my-14)/12;
            Action a=event.isLeftMouse()&&x>=mx&&x<mx+mw&&y>=my+14&&index<actions.size()?actions.get(index):null;
            actions.clear();if(a!=null)a.run.run();return true;
        }
        if(event.isLeftMouse()&&!draft.startsWith("/")&&SocialChat.c().tabs&&y>=screen.height-32&&y<screen.height-20){
            for(var t:tabs)if(x>=t.x&&x<t.x+t.width){
                if(t.id.equals("<"))page=displayedPage-1;else if(t.id.equals(">"))page=displayedPage+1;else SocialChat.select(t.id);return true;
            }
        }
        boolean typing=!draft.isEmpty();
        if(!typing&&SocialChat.c().tabs){
            if(SocialChat.next.matchesMouse(event)){SocialChat.cycle(1);return true;}
            if(SocialChat.previous.matchesMouse(event)){SocialChat.cycle(-1);return true;}
        }
        if(!event.isLeftMouse()&&!event.isRightMouse())return false;
        var finder=new ActiveTextCollector.ClickableStyleFinder(mc.font,x,y).includeInsertions(true);
        mc.gui.hud.getChat().captureClickableText(finder,screen.height,mc.gui.hud.getGuiTicks(),mode);
        var style=finder.result();Object target=SocialChat.target(style);anchorX=x;anchorY=y;
        if(target instanceof ChatFacts.Person p&&SocialChat.c().menu){
            if(event.isRightMouse()){player(screen,p);return true;}
            return style.getClickEvent() instanceof ClickEvent.Custom c&&c.id().equals(((ClickEvent.Custom)SocialChat.marker()).id());
        }
        if(target instanceof ChatFacts.Point p&&SocialChat.c().coordinates&&(!typing||event.isRightMouse())){point(screen,p);return true;}
        return false;
    }
    private void command(ChatFacts.Person p,String verb){
        if(!SocialChat.on()||!p.equals(ChatFacts.online(p.name()))){SocialChat.status("Player is no longer on this instance.");return;}
        if(verb.equals("msg")){mc.gui.setScreen(new ChatScreen("/msg "+p.name()+" ",false));return;}
        if(verb.equals("profile"))ProfileNotes.expect(p);
        mc.getConnection().sendCommand(verb+" "+p.name());
    }
    private void player(ChatScreen s,ChatFacts.Person p){
        var cfg=SocialChat.c();var note=cfg.notes?cfg.notebook.get(p.key()):null;
        menuTitle=p.name()+(note!=null&&!note.tags.isBlank()?" · "+note.tags:"");
        action("View profile",()->command(p,"profile"));action("Message",()->command(p,"msg"));
        action("Request trade",()->command(p,"trade"));action("Teleport to player",()->command(p,"tpa"));
        action("Invite player here",()->command(p,"tpahere"));
        if(cfg.notes)action("Private note",()->SocialScreen.editNote(s,p));
        action("Hide messages",()->{var r=new SocialConfig.Rule("Hide "+p.name(),"");r.users=p.name();cfg.filterRules.add(r);SocialChat.persist();SocialChat.refresh();});
        action("Copy username",()->mc.keyboardHandler.setClipboard(p.name()));
    }
    private void point(ChatScreen s,ChatFacts.Point p){
        menuTitle=p.text();
        if(SocialChat.c().distance&&mc.player!=null)menuTitle+=" · "+Math.round(Math.hypot(mc.player.getX()-p.x(),mc.player.getZ()-p.z()))+" m";
        action("Copy coordinates",()->mc.keyboardHandler.setClipboard(p.text()));
        action("Open map here",()->report(ChartedSupport.chat("",p.x(),0,p.z(),0,false,true)));
        action("Temporary waypoint…",()->pin(s,p,false));action("Permanent waypoint…",()->pin(s,p,true));
    }
    static void report(String s){if(!s.isEmpty())SocialChat.status(s);}
    private void pin(ChatScreen s,ChatFacts.Point p,boolean permanent){
        if(!ChartedSupport.available()){report(ChartedSupport.REQUIRED);return;}
        String[] input={"Chat "+p.x()+", "+p.z(),p.y()==null?"":p.y().toString()};
        mc.gui.setScreen(new SocialScreen(s,permanent?"Permanent waypoint":"Temporary waypoint",v->{
            v.field("Name",()->input[0],n->input[0]=n);v.field("Height (Y)",()->input[1],n->input[1]=n);
            v.info("X "+p.x()+"    Z "+p.z());
            v.action("Save waypoint",()->{try{int y=Integer.parseInt(input[1].strip());
                if(y< -64||y>319)throw new NumberFormatException();
                String result=ChartedSupport.chat(input[0].strip(),p.x(),y,p.z(),SocialConfig.color(SocialChat.c().pinColor),permanent,false);
                if(result.startsWith("Saved ")){v.onClose();report(result);}else v.error(result);
            }catch(NumberFormatException e){v.error("Enter a height from -64 to 319.");}});
        }));
    }
}

