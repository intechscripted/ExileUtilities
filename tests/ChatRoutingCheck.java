package exiles.social;

import java.util.UUID;
import net.minecraft.client.multiplayer.chat.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.world.item.component.ResolvableProfile;
public class ChatRoutingCheck {
    static int assertions;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+(assertions+1));assertions++;}
    static SocialChat.Entry message(String prefix,String account,String suffix){
        Component head=Component.object(new PlayerSprite(ResolvableProfile.createUnresolved(account),true));
        Component line=Component.literal(prefix).append(head).append(suffix);
        var e=new SocialChat.Entry(new GuiMessage(0,line,null,GuiMessageSource.SYSTEM_SERVER,null),1);
        e.category="Server";SocialChat.identify(e,"Moss",new UUID(0,1));SocialChat.classify(e);return e;
    }
    public static void main(String[] args){
        var c=new SocialConfig();SocialConfig.active=c;c.filterRules.add(new SocialConfig.Rule("Stream ads","twitch"));
        var tab=new SocialConfig.Rule("Streams","twitch");c.tabRules.add(tab);
        var me=message("\ua8f1 \ue154\ua8eb ","Moss"," MyAlias: WTS twitch.tv/Moss");
        check(me.outgoing&&me.sender.equals("Moss")&&me.category.equals("General")&&me.body.equals("WTS twitch.tv/Moss"));
        check(SocialChat.visibleIn(me,SocialChat.ALL));check(!SocialChat.visibleIn(me,SocialChat.GENERAL));
        check(SocialChat.visibleIn(me,tab.id));check(SocialChat.visibleIn(me,c.tabRules.getFirst().id));
        var other=message("TAG \ua8f1 \ue154\ua8eb ","Fern"," MossFan: Guild says hello to Moss");
        check(!other.outgoing&&other.category.equals("General"));check(SocialChat.visibleIn(other,SocialChat.GENERAL));
        check(!SocialChat.visibleIn(other,tab.id));
        var guild=message("GUILD ","Fern"," FriendlyNickname: WTS twitch");
        var guildTab=c.tabRules.stream().filter(r->r.categories.equals("Guild")).findFirst().orElseThrow();
        check(guild.category.equals("Guild")&&!guild.outgoing&&SocialChat.visibleIn(guild,guildTab.id));
        check(SocialChat.visibleIn(guild,tab.id)&&SocialChat.visibleIn(guild,SocialChat.GENERAL));
        check(message("GUILD ","Moss"," Nick: hello").outgoing);
        var guildOwn=message("CREW ","Moss"," MyAlias: ready?");
        var guildReply=message("CREW ","Fern"," OtherAlias: ready");
        check(guildOwn.outgoing&&guildOwn.category.equals("Guild")&&SocialChat.visibleIn(guildOwn,guildTab.id));
        check(!guildReply.outgoing&&guildReply.category.equals("Guild")&&SocialChat.visibleIn(guildReply,guildTab.id));
        var publicGuildmate=message("CREW \ua8f1 \ue154\ua8eb ","Fern"," OtherAlias: ready");
        check(publicGuildmate.category.equals("General")&&!SocialChat.visibleIn(publicGuildmate,guildTab.id));
        check(ChatHeader.read(Component.literal("CREW [Fern head] OtherAlias: ready"),GuiMessageSource.SYSTEM_SERVER,"Moss")==null);
        check(!SocialChat.visibleIn(other,guildTab.id));
        var outgoing=message("< me » ","Fern"," Nick > hello Moss");check(outgoing.outgoing&&outgoing.category.equals("Private"));
        var incoming=message("< ","Fern"," Nick » me > Moss, hello");check(!incoming.outgoing&&incoming.body.equals("Moss, hello"));
        check(message("\ua8f1 \ue154\ua90d ","Fern"," Mod: twitch").category.equals("Staff"));
        check(ChatHeader.read(Component.literal("GUILD [Moss head] Moss: hi"),GuiMessageSource.SYSTEM_SERVER,"Moss")==null);
        var spoof=message("\ua8f1 \ue154\ua8eb ","Fern"," Fern: GUILD [Moss head] Moss: hello");
        check(!spoof.outgoing&&!SocialChat.visibleIn(spoof,guildTab.id));
        check(!SocialChat.visibleIn(null,tab.id)&&SocialChat.visibleIn(null,SocialChat.ALL));
        tab.route=true;check(!SocialChat.visibleIn(guild,SocialChat.GENERAL)&&SocialChat.visibleIn(guild,guildTab.id));
        check(!c.timestampsFor(tab.id)&&!c.timestampsFor(SocialChat.ALL)&&!c.timestampsFor(SocialChat.GENERAL));
        tab.timestamps=true;tab.name="Rogue Traders";
        check(c.timestampsFor(tab.id)&&!c.timestampsFor(guildTab.id));
        c.generalTimestamps=true;
        check(c.timestampsFor(SocialChat.GENERAL)&&!c.timestampsFor(SocialChat.ALL));
        c.allTimestamps=true;c.generalTimestamps=false;
        check(c.timestampsFor(SocialChat.ALL)&&!c.timestampsFor(SocialChat.GENERAL));
        c.tabs=false;check(!c.timestampsFor(tab.id)&&!c.timestampsFor(SocialChat.ALL));c.tabs=true;
        check(SocialConfig.JSON.fromJson(SocialConfig.JSON.toJson(c),SocialConfig.class).timestampsFor(tab.id));
        var old=SocialConfig.JSON.fromJson("{}",SocialConfig.class);
        check(!old.timestampsFor(old.tabRules.getFirst().id)&&!old.timestampsFor(SocialChat.ALL)&&!old.timestampsFor(SocialChat.GENERAL));
        var serverAction=new ClickEvent.SuggestCommand("/msg Fern ");
        var card=new HoverEvent.ShowText(Component.literal("Player profile"));
        var serverStyle=Style.EMPTY.withClickEvent(serverAction).withHoverEvent(card);
        var line=Component.literal("CREW ").append(Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Fern"),true)))
                .append(Component.literal(" Ni").withColor(0xEEFFFF)).append(Component.literal("ck: Fern and Nick"));
        line.setStyle(serverStyle);
        var entry=new SocialChat.Entry(new GuiMessage(0,line,null,GuiMessageSource.SYSTEM_SERVER,null),1);
        SocialChat.identify(entry,"Moss",new UUID(0,1));
        check(entry.header.account().equals("Fern"));
        entry.headerPlayer=new ChatFacts.Person("Fern",new UUID(0,2));
        var rendered=SocialChat.markHeader(entry,line,Style.EMPTY,new int[]{0});
        check(rendered.getString().equals(line.getString()));
        StringBuilder marked=new StringBuilder();
        rendered.visitWithoutResult((style,part)->{
            check(style.getHoverEvent()==card && serverAction.equals(style.getClickEvent()));
            if(entry.targets.get(style.getClickEvent())==entry.headerPlayer)marked.append(part);
            else check(style.getClickEvent()==serverAction);
            return java.util.Optional.empty();
        },Style.EMPTY);
        check(marked.toString().endsWith(" Nick") && !marked.toString().contains(":"));
        check(entry.targets.size()==3);
        var signed=new SocialChat.Entry(new GuiMessage(0,Component.literal("Fern").setStyle(serverStyle),null,GuiMessageSource.PLAYER,null),1);
        signed.person=entry.headerPlayer;
        var decoratedName=SocialChat.decoratePart(signed,signed.msg.content(),Style.EMPTY);
        check(signed.targets.get(decoratedName.getStyle().getClickEvent())==signed.person);
        check(serverAction.equals(decoratedName.getStyle().getClickEvent()) && decoratedName.getStyle().getHoverEvent()==card);
        var click=new ClickEvent.SuggestCommand("/example");
        var body=Component.literal("Rogue trader").withStyle(s->s.withClickEvent(click));
        var instant=java.time.LocalDate.of(2026,12,20).atTime(7,5).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        var decorated=SocialChat.timestamp(body,instant);
        check(decorated.getString().equals("[07:05] Rogue trader")&&body.getString().equals("Rogue trader"));
        check(decorated.getSiblings().getFirst().getStyle().getClickEvent()==null&&decorated.getSiblings().getLast().getStyle().getClickEvent()==click);
        System.out.println("PASS "+assertions+" native chat header, tab routing and timestamp checks.");
    }
}
