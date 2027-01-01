package exiles.social;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/** Compact native rows. Pages keep their drafts when resized or when returning from a child. */
public final class SocialScreen extends Screen {
    private final Screen parent;
    private final Consumer<SocialScreen> populate;
    private final List<BiConsumer<Integer,Integer>> rows=new ArrayList<>();
    private final List<RunnableLabel> labels=new ArrayList<>();
    private record RunnableLabel(int x,int y,String text,int max){}
    private int page,left,top,span;
    private String query="";
    private String error="";
    SocialScreen(Screen parent,String title,Consumer<SocialScreen> populate){
        super(Component.literal(title));this.parent=parent;this.populate=populate;
    }
    static SocialConfig cfg(){return SocialConfig.get();}
    /** After a change from outside. */
    public static void apply(){SocialChat.persist();SocialChat.refresh();}
    public static SocialScreen home(Screen parent){
        return new SocialScreen(parent,"Chat & players",s->{
            s.link("Chat manager",p->{
                p.toggle("Chat filters",()->cfg().filters,v->cfg().filters=v);
                p.action("Edit filters",()->p.rules("Filters",cfg().filterRules));
                p.toggle("Keyword alerts",()->cfg().alerts,v->cfg().alerts=v);
                p.action("Edit alerts",()->p.rules("Keyword alerts",cfg().alertRules));
                p.action("Personal mentions",()->p.rule("Personal mentions",null,cfg().mentions));
                p.toggle("Chat tabs",()->cfg().tabs,v->cfg().tabs=v);
                p.action("Edit and reorder tabs",()->p.rules("Chat tabs",cfg().tabRules));
                p.link("Hidden messages",SocialScreen::hidden);
                p.link("Chat preferences",v->{
                    v.field("Messages kept",()->""+cfg().history,t->{try{cfg().history=Math.clamp(Integer.parseInt(t),10,SocialConfig.MOST);}catch(NumberFormatException ignored){}});
                    v.toggle("Alert on hidden messages",()->cfg().alertHidden,t->cfg().alertHidden=t);
                    v.toggle("Allow multiple alerts",()->cfg().multipleAlerts,t->cfg().multipleAlerts=t);
                    v.link("Clear local chat history",confirm->confirm.action("Confirm clear history",()->{
                        SocialChat.clearLocal();Minecraft.getInstance().gui.hud.getChat().clearMessages(false);confirm.onClose();
                    }));
                    for(String cat:SocialConfig.CATEGORIES)v.toggle("Protect "+cat,()->SocialConfig.has(cfg().protectedCategories,cat),t->cfg().protectedCategories=t?SocialConfig.add(cfg().protectedCategories,cat):String.join(", ",Arrays.stream(cfg().protectedCategories.split(",")).map(String::strip).filter(n->!n.equalsIgnoreCase(cat)).toList()));
                });
            });
            s.link("Player utilities",p->{
                p.toggle("Player interaction menu",()->cfg().menu,v->cfg().menu=v);
                p.toggle("Private player notes",()->cfg().notes,v->cfg().notes=v);
                p.link("Player notebook",SocialScreen::notebook);
            });
            s.link("Map & navigation",p->{
                p.toggle("Clickable chat coordinates",()->cfg().coordinates,v->cfg().coordinates=v);
                p.toggle("Show horizontal distance",()->cfg().distance,v->cfg().distance=v);
                p.field("Pin colour (hex)",()->cfg().pinColor,t->{if(t.matches("#?[a-fA-F0-9]{6}"))cfg().pinColor=t;});
            });
            s.action("Key binds",s::controls);
        });
    }
    private void controls(){minecraft.gui.setScreen(new KeyBindsScreen(this,minecraft.options));}
    void link(String title,Consumer<SocialScreen> content){action(title,()->open(title,content));}
    void open(String title,Consumer<SocialScreen> content){minecraft.gui.setScreen(new SocialScreen(this,title,content));}
    void action(String title,Runnable run){rows.add((x,y)->button(x,y,span,title,run));}
    void info(String line){rows.add((x,y)->labels.add(new RunnableLabel(x+3,y+5,line,span-6)));}
    private void button(int x,int y,int w,String text,Runnable run){
        var label=Component.literal(text);
        var b=Button.builder(Component.literal(font.plainSubstrByWidth(text,w-8)),v->run.run()).bounds(x,y,w,18);
        if(font.width(text)>w-8)b.tooltip(Tooltip.create(label));addRenderableWidget(b.build());
    }
    void toggle(String label,BooleanSupplier get,Consumer<Boolean> set){
        action(label+"   "+(get.getAsBoolean()?"On":"Off"),()->{set.accept(!get.getAsBoolean());changed();});
    }
    void field(String label,Supplier<String> get,Consumer<String> set){
        rows.add((x,y)->{
            int gutter=Math.min(span/2,118);
            labels.add(new RunnableLabel(x+2,y+5,label,gutter-4));
            var box=new EditBox(font,x+gutter,y,span-gutter,18,Component.literal(label));
            box.setMaxLength(2048);box.setValue(get.get());box.setResponder(set);addRenderableWidget(box);
        });
    }
    private void choice(String label,Supplier<String> get,Consumer<String> set,String... choices){
        action(label+"   "+get.get(),()->{set.accept(choices[(Arrays.asList(choices).indexOf(get.get())+1)%choices.length]);changed();});
    }
    private void changed(){SocialChat.persist();SocialChat.refresh();rebuildWidgets();}
    @Override protected void init(){
        rows.clear();labels.clear();populate.accept(this);
        span=Math.min(300,width-20);left=(width-span)/2;
        int capacity=Math.max(1,(height-62)/21),pages=Math.max(1,(rows.size()+capacity-1)/capacity);
        page=Math.clamp(page,0,pages-1);int count=Math.min(capacity,rows.size()-page*capacity);
        top=Math.max(6,(height-(Math.min(capacity,rows.size())*21+52))/2);
        for(int i=0;i<count;i++)rows.get(page*capacity+i).accept(left,top+19+i*21);
        int foot=top+22+Math.min(capacity,rows.size())*21;
        if(pages>1){
            button(left,foot,30,"<",()->{page=Math.floorMod(page-1,pages);rebuildWidgets();});
            button(left+34,foot,span-68,"Back   "+(page+1)+"/"+pages,this::onClose);
            button(left+span-30,foot,30,">",()->{page=(page+1)%pages;rebuildWidgets();});
        }else button(left,foot,span,"Back",this::onClose);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.text(font,getTitle(),left,top+2,0xffbde1dc,true);
        if(!error.isEmpty())g.text(font,font.plainSubstrByWidth(error,span),left,Math.min(height-10,top+44+Math.min(Math.max(1,(height-62)/21),rows.size())*21),0xffffaaaa,true);
        for(var l:labels)g.text(font,font.plainSubstrByWidth(l.text,l.max),l.x,l.y,0xffdddddd,true);
        super.extractRenderState(g);
    }
    @Override public boolean isPauseScreen(){return false;}
    void error(String text){error=text;}
    @Override public void onClose(){SocialChat.persist();SocialChat.refresh();minecraft.gui.setScreen(parent);}
    private void rules(String title,List<SocialConfig.Rule> list){
        open(title,s->{s.action("Add rule",()->s.rule(title,list,null));
            if(list==cfg().tabRules){
                s.toggle("All timestamps",()->cfg().allTimestamps,v->cfg().allTimestamps=v);
                s.toggle("General timestamps",()->cfg().generalTimestamps,v->cfg().generalTimestamps=v);
            }
            for(var r:list)s.action((r.enabled?"":"[Off] ")+r.name,()->s.rule(title,list,r));});
    }
    private void rule(String title,List<SocialConfig.Rule> list,SocialConfig.Rule original){
        var r=original==null?new SocialConfig.Rule():SocialConfig.JSON.fromJson(SocialConfig.JSON.toJson(original),SocialConfig.Rule.class);
        boolean tab=list==cfg().tabRules, alert=list==null||list==cfg().alertRules;
        open(original==null?"New rule":original.name,s->{
            s.action("Save rule",()->{
                if(r.name.isBlank()||list!=null&&!tab&&r.words.isBlank()&&r.users.isBlank()&&r.categories.isBlank()){s.error("Enter a name and a word, user or category.");return;}
                if(list==null)cfg().mentions=r;
                else if(original==null)list.add(r);else list.set(list.indexOf(original),r);
                s.onClose();
            });
            s.toggle("Enabled",()->r.enabled,v->r.enabled=v);
            s.field("Name",()->r.name,v->r.name=v);
            if(tab)s.toggle("Show timestamps",()->r.timestamps,v->r.timestamps=v);
            if(list!=null)s.field("Include words",()->r.words,v->r.words=v);
            s.field("Exclude words",()->r.except,v->r.except=v);
            s.toggle("Exact words",()->r.exact,v->r.exact=v);
            s.field("Include users",()->r.users,v->r.users=v);
            s.field("Exclude users",()->r.excludedUsers,v->r.excludedUsers=v);
            s.link("Message categories",p->{p.info("Leave all clear to include every category.");
                for(String cat:SocialConfig.CATEGORIES)p.toggle(cat,()->SocialConfig.has(r.categories,cat),v->r.categories=v?SocialConfig.add(r.categories,cat):String.join(",",Arrays.stream(r.categories.split(",")).map(String::strip).filter(x->!x.equals(cat)).toList()));});
            if(tab)s.toggle("Remove matches from General",()->r.route,v->r.route=v);
            if(tab||alert){
                s.field("Colour (hex)",()->r.color,v->{if(v.matches("#?[A-Fa-f0-9]{6}"))r.color=v;});
                s.choice("Sound",()->r.sound,v->r.sound=v,"None","Chime","Bell");
                s.field("Volume (0-100)",()->""+r.volume,v->{try{r.volume=Math.clamp(Integer.parseInt(v),0,100);}catch(NumberFormatException ignored){}});
            }
            if(alert){
                s.field("Cooldown (seconds)",()->""+r.cooldown,v->{try{r.cooldown=Math.clamp(Integer.parseInt(v),0,3600);}catch(NumberFormatException ignored){}});
                s.toggle("Show notification",()->r.banner,v->r.banner=v);
                s.toggle("Flash unfocused window",()->r.unfocused,v->r.unfocused=v);
            }
            if(tab&&original!=null)for(int move:List.of(-1,1))s.action(move<0?"Move tab earlier":"Move tab later",()->{int i=list.indexOf(original);Collections.swap(list,i,Math.clamp(i+move,0,list.size()-1));s.onClose();});
            if(original!=null&&list!=null)s.action("Remove rule",()->{list.remove(original);s.onClose();});
        });
    }
    private void search(){field("Search",()->query,v->query=v);action("Apply search",()->{page=0;rebuildWidgets();});}
    private boolean includes(String text){return text.toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT));}
    private static String when(long epoch){return Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM HH:mm"));}
    private static void hidden(SocialScreen s){
        s.search();
        int start=s.rows.size();
        for(var it=SocialChat.history.descendingIterator();it.hasNext();){
            var e=it.next();if(e.reason.isEmpty()||!s.includes(e.text+" "+e.sender+" "+e.reason))continue;
            s.action(when(e.time)+"   "+e.text,()->s.open("Filtered message",p->{
                p.info(when(e.time)+"   "+e.reason);if(!e.sender.isEmpty())p.info("From "+e.sender);
                for(var line:p.font.getSplitter().splitLines(e.text,p.span>0?p.span-6:Math.min(p.width-26,294),net.minecraft.network.chat.Style.EMPTY))p.info(line.getString(4096));
                p.action("Reveal in chat",()->{e.revealed=true;p.onClose();});
            }));
        }
        if(s.rows.size()==start)s.info(s.query.isBlank()?"No hidden messages yet.":"No matching hidden messages.");
    }
    private static void notebook(SocialScreen s){
        if(!cfg().notes){s.info("Enable private player notes first.");return;}
        s.search();s.action("Create note for username",()->s.open("Choose a player",p->{
            p.field("Username",()->p.query,v->p.query=v);p.action("Continue",()->{
                String n=p.query.strip();if(!ChatFacts.USER.matcher(n).matches())return;
                var person=ChatFacts.online(n);p.editNote(person!=null?person:new ChatFacts.Person(n,null));});
        }));
        for(var entry:cfg().notebook.entrySet()){
            var n=entry.getValue();if(s.includes(n.name+" "+n.tags+" "+n.text))s.action(n.name+(n.tags.isBlank()?"":"   "+n.tags),()->s.note(entry.getKey(),n.name));
        }
        if(cfg().notebook.isEmpty())s.info("No private notes yet.");
    }
    void editNote(ChatFacts.Person p){note(p.key(),p.name());}
    static void editNote(Screen parent,ChatFacts.Person p){Minecraft.getInstance().gui.setScreen(new NoteScreen(parent,p.key(),p.name()));}
    private void note(String key,String name){minecraft.gui.setScreen(new NoteScreen(this,key,name));}
    static String date(long time){return when(time);}
}

