package exiles.social;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.chat.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import exiles.combat.CombatHud;

public final class SocialChat {
    static final String GENERAL="@general", ALL="@all";
    private static final DateTimeFormatter CHAT_TIME=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT).withZone(ZoneId.systemDefault());
    static String selected=GENERAL;
    static final ArrayDeque<Entry> history=new ArrayDeque<>();
    static final IdentityHashMap<GuiMessage,Entry> index=new IdentityHashMap<>();
    static final Map<String,Integer> unread=new HashMap<>();
    static final Map<String,Long> cooldowns=new HashMap<>();
    static final SystemToast.SystemToastId ALERT=new SystemToast.SystemToastId(3000);
    static KeyMapping previous,next;
    private static Object connection;
    private static long session;
    private static boolean joined;
    public static ChatFacts.Person signed;
    static final class Entry {
        final GuiMessage msg;final long time=System.currentTimeMillis();final long sessionId;
        String text,body,category,sender="",reason="";ChatFacts.Person person;
        boolean outgoing;
        ChatHeader header; ChatFacts.Person headerPlayer;
        int color; boolean revealed;
        final Map<ClickEvent,Object> targets=new IdentityHashMap<>();
        Entry(GuiMessage msg,long sessionId){this.msg=msg;this.sessionId=sessionId;text=msg.content().getString();body=text;}
    }
    static boolean on(){return CombatHud.on(Minecraft.getInstance());}
    static SocialConfig c(){return SocialConfig.get();}
    public static void register(KeyMapping.Category category){
        ChatOverlay.register();
        ProfileNotes.register(); next=bind("nextchat",category,KeyMappingContext.IN_SCREEN);previous=bind("prevchat",category,KeyMappingContext.IN_SCREEN);
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            session(mc);boolean active=on();
            if(active&&!joined)refresh();joined=active;
        });
    }
    private static long session(Minecraft mc){
        if(connection!=mc.getConnection()){connection=mc.getConnection();session++;cooldowns.clear();}
        return session;
    }
    private static KeyMapping bind(String name,KeyMapping.Category c,KeyMappingContext ctx){
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities."+name,InputConstants.UNKNOWN.getValue(),c),ctx);
    }
    static void persist(){try{SocialConfig.save();}catch(IllegalStateException e){status(e.getMessage());}}
    static void status(String s){Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(s),false);}
    public static void receive(GuiMessage msg){
        if(!on())return;
        var mc=Minecraft.getInstance();var e=new Entry(msg,session(mc));e.person=signed;
        // Trust only a name in the header whose interactive player metadata agrees with the player list.
        int[] offset={0};String[] prefix={""};
        msg.content().visitWithoutResult((style,part)->{
            int start=offset[0];offset[0]+=part.length();
            if(start>240 || e.text.substring(0,Math.min(start,e.text.length())).contains(": "))return Optional.empty();
            var p=ChatFacts.verified(style,part);
            if(p!=null&&(e.person==null||e.person.equals(p))){e.person=p;prefix[0]=e.text.substring(0,start);}
            return Optional.empty();
        },Style.EMPTY);
        e.category=ChatFacts.category(msg,e.person,prefix[0]);
        if(e.person!=null)e.sender=e.person.name();
        var self=mc.player.getGameProfile();
        identify(e,self.name(),self.id());
        if(e.header!=null){
            var online=ChatFacts.online(e.header.account());
            e.headerPlayer=online!=null?online:new ChatFacts.Person(e.header.account(),null);
        }
        history.addLast(e);index.put(msg,e);
        while(history.size()>c().history){var old=history.removeFirst();index.remove(old.msg);}
        classify(e);
        if(c().tabs)for(var r:c().tabRules)if(matches(r,e)&&!r.id.equals(selected)){
            if(!e.outgoing){
                unread.merge(r.id,1,(a,b)->Math.min(9999,a+b));
                if(e.reason.isEmpty()&&!r.sound.equals("None"))sound(r);
            }
        }
        if(!e.outgoing&&c().alerts&&(e.reason.isEmpty()||c().alertHidden))alerts(e,mc);
    }
    static void identify(Entry e,String self,UUID id){
        var header=ChatHeader.read(e.msg.content(),e.msg.source(),self);
        e.header=header;
        if(header!=null){
            e.category=header.category();e.sender=header.sender();e.body=header.body();e.outgoing=header.outgoing();
        }else if(e.msg.content().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr){
            Object[] args=tr.getArgs();
            if((tr.getKey().equals("chat.type.text")||tr.getKey().startsWith("commands.message.display."))&&args.length>=2){
                Object content=args[args.length-1];e.body=content instanceof Component part?part.getString():String.valueOf(content);
            }
            e.outgoing=tr.getKey().equals("commands.message.display.outgoing");
        }
        if(e.person!=null&&id.equals(e.person.uuid()))e.outgoing=true;
    }
    static void classify(Entry e){
        e.reason="";
        if(!c().filters||SocialConfig.has(c().protectedCategories,e.category)||e.category.equals("Client"))return;
        for(var r:c().filterRules)if(matches(r,e)){e.reason=r.name;return;}
    }
    static boolean matches(SocialConfig.Rule r,Entry e){return r.matches(e.body,e.sender,e.category);}
    public static boolean visible(GuiMessage m){
        return !on()||visibleIn(index.get(m),selected);
    }
    static boolean visibleIn(Entry e,String tab){
        if(c().tabs&&tab.equals(ALL))return true;
        if(c().tabs&&!tab.equals(GENERAL))return e!=null&&c().tabRules.stream().anyMatch(r->r.id.equals(tab)&&matches(r,e));
        if(e==null)return true;
        return (e.reason.isEmpty()||e.revealed)&&(!c().tabs||c().tabRules.stream().noneMatch(r->r.route&&matches(r,e)));
    }
    /** Nothing may be thrown away while the player is between two lobbies. */
    public static int limit(int vanilla){return on()?c().history:Math.max(vanilla,c().history);}
    static void refresh(){
        if(!on())return;
        while(history.size()>c().history){var old=history.removeFirst();index.remove(old.msg);}
        if(!keys().contains(selected))selected=GENERAL;
        for(var e:history)classify(e);
        var chat=Minecraft.getInstance().gui.hud.getChat();chat.resetChatScroll();chat.rescaleChat();
    }
    static List<String> keys(){
        var ids=new ArrayList<>(List.of(ALL,GENERAL));for(var r:c().tabRules)if(r.enabled)ids.add(r.id);return ids;
    }
    static String title(String id){if(ALL.equals(id))return "All";if(GENERAL.equals(id))return "General";return c().tabRules.stream().filter(r->r.id.equals(id)).map(r->r.name).findFirst().orElse("Chat");}
    static void select(String id){selected=id;unread.remove(id);refresh();}
    static void cycle(int step){var ids=keys();select(ids.get(Math.floorMod(ids.indexOf(selected)+step,ids.size())));}
    public static void deletion(MessageSignature sig){
        if(sig==null)return;
        history.removeIf(e->{if(!sig.equals(e.msg.signature()))return false;index.remove(e.msg);return true;});
    }
    public static List<GuiMessage> past(){
        if(!on())return List.of();
        long current=session(Minecraft.getInstance());return history.stream().filter(e->e.sessionId!=current).map(e->e.msg).toList();
    }
    public static void clearLocal(){history.clear();index.clear();unread.clear();}
    private static void alerts(Entry e,Minecraft mc){
        var hits=new ArrayList<SocialConfig.Rule>();
        var personal=c().mentions;
        if(personal.enabled&&SocialConfig.Rule.pattern(mc.player.getGameProfile().name(),true).matcher(e.body).find()&&matches(personal,e))hits.add(personal);
        for(var r:c().alertRules)if(matches(r,e))hits.add(r);
        long now=System.currentTimeMillis();
        for(var r:hits){
            if(e.color==0)e.color=SocialConfig.color(r.color);
            if(!claim(cooldowns,r.id,now,1000L*r.cooldown))continue;
            sound(r);
            if(r.banner)SystemToast.add(mc.gui.toastManager(),ALERT,Component.literal(r.name).withColor(SocialConfig.color(r.color)),Component.literal(mc.font.plainSubstrByWidth(e.text,190)));
            if(r.unfocused&&!mc.isWindowActive())org.lwjgl.sdl.SDLVideo.SDL_FlashWindow(mc.getWindow().handle(),org.lwjgl.sdl.SDLVideo.SDL_FLASH_BRIEFLY);
            if(!c().multipleAlerts)break;
        }
    }
    static void sound(SocialConfig.Rule r){
        if(r.sound.equals("None")||r.volume==0)return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(r.sound.equals("Bell")?SoundEvents.NOTE_BLOCK_BELL:SoundEvents.NOTE_BLOCK_PLING,1,r.volume/100f));
    }
    static boolean claim(Map<String,Long> deadlines,String id,long now,long period){
        if(now<deadlines.getOrDefault(id,0L))return false;
        deadlines.put(id,now+period);return true;
    }
    static Object target(Style s){
        if(s==null||s.getClickEvent()==null)return null;
        for(var it=history.descendingIterator();it.hasNext();){var e=it.next();if(e.sessionId!=session)continue;
            Object v=e.targets.get(s.getClickEvent());if(v!=null)return v;}
        return null;
    }
    static Component timestamp(Component body,long arrival){
        var clock=Component.literal("["+CHAT_TIME.format(Instant.ofEpochMilli(arrival))+"] ").withColor(0xaaaaaa);
        return Component.empty().append(clock).append(body);
    }
    public static GuiMessage decorate(GuiMessage msg){
        var e=index.get(msg);if(e==null||!on())return msg;
        boolean timed=c().timestampsFor(selected);
        Component body=msg.content();
        var signature=msg.signature();
        if(e.sessionId!=session){
            var archive=Component.empty();
            msg.content().visitWithoutResult((style,part)->{archive.append(Component.literal(part).setStyle(style.withClickEvent(null).withHoverEvent(null).withInsertion(null)));return Optional.empty();},Style.EMPTY);
            body=archive;
            signature=null;
        }else if(c().coordinates||c().menu||e.color!=0){
            e.targets.clear();
            body=decoratePart(e,body,Style.EMPTY);
            if(c().menu && e.headerPlayer!=null)
                body=markHeader(e,body,Style.EMPTY,new int[]{0});
            if(e.color!=0)body=Component.literal("\u258f").withColor(e.color).append(body);
        }else if(!timed)return msg;
        if(timed)body=timestamp(body,e.time);
        return new GuiMessage(msg.addedTime(),body,signature,msg.source(),msg.tag());
    }
    static Component decoratePart(Entry e,Component node,Style parent){
        var style=node.getStyle().applyTo(parent);
        var result=node.plainCopy().setStyle(style);
        if(node.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr){
            Object[] args=tr.getArgs().clone();
            for(int i=0;i<args.length;i++)if(args[i] instanceof Component part)args[i]=decoratePart(e,part,style);
            result=Component.translatableWithFallback(tr.getKey(),tr.getFallback(),args).setStyle(style);
        }
        if(node.getContents() instanceof PlainTextContents literal){
            String s=literal.text();ChatFacts.Person p=e.person;
            if(c().menu&&e.header==null&&p!=null&&(s.strip().equalsIgnoreCase(p.name())||s.strip().equalsIgnoreCase(p.name()+":"))){
                result.setStyle(playerStyle(e,style,p));
            }else if(c().coordinates&&style.getClickEvent()==null){
                var hits=ChatFacts.points(s);
                if(!hits.isEmpty()){
                    result=Component.empty().setStyle(style);int at=0;
                    for(var h:hits){result.append(Component.literal(s.substring(at,h.from())));var mark=marker();e.targets.put(mark,h.point());
                        result.append(Component.literal(s.substring(h.from(),h.to())).setStyle(style.withUnderlined(true).withClickEvent(mark)));at=h.to();}
                    result.append(Component.literal(s.substring(at)));
                }
            }
        }
        for(var child:node.getSiblings())result.append(decoratePart(e,child,style));
        return result;
    }
    // Only the verified head and display name get an action. A single text run can
    // contain the last part of the name, the separator and the entire message.
    static Component markHeader(Entry entry,Component node,Style parent,int[] offset){
        if(offset[0]>=entry.header.nameEnd())return node;
        var style=node.getStyle().applyTo(parent);
        var own=node.plainCopy().setStyle(style);
        int start=offset[0];
        offset[0]+=own.getString().length();
        int left=Math.max(0,entry.header.headStart()-start);
        int right=Math.min(offset[0],entry.header.nameEnd())-start;
        MutableComponent result=Component.empty().setStyle(style);
        if(left<right && node.getContents() instanceof PlainTextContents literal){
            String text=literal.text();
            if(left>0)result.append(text.substring(0,left));
            result.append(Component.literal(text.substring(left,right)).setStyle(playerStyle(entry,style,entry.headerPlayer)));
            if(right<text.length())result.append(text.substring(right));
        }else if(left<right && node.getContents() instanceof net.minecraft.network.chat.contents.ObjectContents object
                && object.contents() instanceof net.minecraft.network.chat.contents.objects.PlayerSprite){
            result.append(own.setStyle(playerStyle(entry,style,entry.headerPlayer)));
        }else result.append(own);
        for(var child:node.getSiblings())result.append(markHeader(entry,child,style,offset));
        return result;
    }
    private static Style playerStyle(Entry entry,Style style,ChatFacts.Person player){
        // Each marked span has its own event identity, even if the server applies
        // one shared click action to both a username and the rest of the line.
        ClickEvent click=switch(style.getClickEvent()){
            case null -> marker();
            case ClickEvent.SuggestCommand v -> new ClickEvent.SuggestCommand(v.command());
            case ClickEvent.RunCommand v -> new ClickEvent.RunCommand(v.command());
            case ClickEvent.Custom v -> new ClickEvent.Custom(v.id(),v.payload());
            case ClickEvent.CopyToClipboard v -> new ClickEvent.CopyToClipboard(v.value());
            case ClickEvent.OpenUrl v -> new ClickEvent.OpenUrl(v.uri());
            case ClickEvent.OpenFile v -> new ClickEvent.OpenFile(v.path());
            case ClickEvent.ShowDialog v -> new ClickEvent.ShowDialog(v.dialog());
            case ClickEvent.ChangePage v -> new ClickEvent.ChangePage(v.page());
            default -> null;
        };
        if(click==null)return style;
        entry.targets.put(click,player);
        // Style returns itself for an equal event. Clear it first to install our instance.
        return style.withClickEvent(null).withClickEvent(click);
    }
    static ClickEvent marker(){return new ClickEvent.Custom(Identifier.fromNamespaceAndPath("exiles_utilities","chat_action"),Optional.empty());}
}


