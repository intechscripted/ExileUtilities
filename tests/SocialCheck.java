package exiles.social;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.*;

public final class SocialCheck {
    private static int checks;
    private static void check(boolean value,String name){if(!value)throw new AssertionError(name);checks++;}
    public static void main(String[] args)throws Exception{
        var c=new SocialConfig();var filter=new SocialConfig.Rule("Ad","Twitch");
        check(filter.matches("Try TWitCh!","Fern","General"),"case and punctuation");
        filter.exact=true;check(!filter.matches("Twitching","Fern","General"),"whole word");
        filter.exact=false;check(filter.matches("Twitching","Fern","General"),"substring");
        filter.except="music";check(!filter.matches("Twitch music","Fern","General"),"exception");
        filter.users="Fern";check(!filter.matches("Twitch","Moss","General"),"include user");
        filter.categories="General";check(!filter.matches("Twitch","Fern","Staff"),"category");
        filter.enabled=false;check(!filter.matches("Twitch","Fern","General"),"disabled");
        check(SocialConfig.Rule.pattern("Moss",true).matcher("@Moss, hello").find(),"mention");
        check(!SocialConfig.Rule.pattern("Moss",true).matcher("Mossy").find(),"no partial mention");
        var alert=new SocialConfig.Rule("Rogue","rogue banker");var trading=c.tabRules.getFirst();
        check(alert.matches("WTB rogue banker drop","","General")&&trading.matches("WTB rogue banker drop","","General"),"multiple routes");
        check(SocialConfig.Rule.pattern("a.b",true).matcher("a.b").find()&&!SocialConfig.Rule.pattern("a.b",true).matcher("aXb").find(),"literal words");
        for(String v:List.of("100, 64, -250","100 64 -250","X: 100 Y: 64 Z: -250","meet at 100, 64, -250"))
            check(ChatFacts.points(v).size()==1&&ChatFacts.points(v).getFirst().point().equals(new ChatFacts.Point(100,64,-250)),"triple");
        check(ChatFacts.points("X: -12 Z: 70").getFirst().point().equals(new ChatFacts.Point(-12,null,70)),"no invented height");
        for(String v:List.of("100 damage","1,000,000","1,000,000 gems","WTB 100 64 250","hit for 123 200 5 damage","X: 30000001 Z: 3","1 1000 4"))
            check(ChatFacts.points(v).isEmpty(),"ignore unrelated numbers");
        var click=new ClickEvent.RunCommand("/tpaccept Moss");
        Map<String,Long> deadlines=new HashMap<>();
        check(SocialChat.claim(deadlines,"mention",7000,3000)&&!SocialChat.claim(deadlines,"mention",9000,3000)&&SocialChat.claim(deadlines,"mention",10000,3000),"alert cooldown");
        SocialConfig.active=c;
        var nativeLink=Component.literal("Server button").setStyle(Style.EMPTY.withClickEvent(click).withBold(true));
        var g=new net.minecraft.client.multiplayer.chat.GuiMessage(0,nativeLink,null,GuiMessageSource.SYSTEM_SERVER,null);
        var entry=new SocialChat.Entry(g,1);var decorated=SocialChat.decoratePart(entry,nativeLink,Style.EMPTY);
        check(decorated.getStyle().isBold()&&decorated.getStyle().getClickEvent()==click,"original style and action");
        var coords=Component.literal("meet at 100 64 -250");var marked=SocialChat.decoratePart(entry,coords,Style.EMPTY);
        check(marked.getString().equals(coords.getString())&&entry.targets.size()==1,"passive coordinate link");
        var caption=Component.empty().append("[").append(Component.literal("Accept").setStyle(Style.EMPTY.withClickEvent(click))).append("]");
        check(ChatFacts.action(caption,"[Accept]").equals("/tpaccept Moss"),"split caption");
        check(ChatFacts.action(caption.copy().append(caption),"[Accept]").isEmpty(),"ambiguous buttons");
        var id=UUID.randomUUID();var identity=new ChatFacts.Person("Moss",id);
        check(identity.key().equals(new ChatFacts.Person("Fern",id).key()),"renamed player");
        check(!identity.key().equals(new ChatFacts.Person("Moss",null).key()),"separate fallback");
        var note=new SocialConfig.Note();note.name="Moss";note.text="Met at spawn.\nBuys coal.";note.tags="Trader, Friend";c.notebook.put(identity.key(),note);
        var temp=Files.createTempDirectory("eu-social-check");var file=temp.resolve("settings.json");
        try{
            var legacy=SocialConfig.JSON.toJsonTree(c).getAsJsonObject();
            legacy.addProperty("autoTpa",true);
            legacy.addProperty("specialEnabled",true);
            legacy.addProperty("keepSpecialChord",false);
            Files.writeString(file,legacy.toString());
            var saved=SocialConfig.load(file);
            var cleaned=SocialConfig.JSON.toJsonTree(saved).getAsJsonObject();
            check(!cleaned.has("autoTpa")&&!cleaned.has("specialEnabled")&&!cleaned.has("keepSpecialChord"),"obsolete settings ignored");
            check(saved.notebook.get(identity.key()).text.equals(note.text),"multiline persistence");
            check(saved.notebook.get(identity.key()).tags.equals(note.tags),"note tags persist");
            saved.history=123;SocialConfig.write(file,saved);check(SocialConfig.load(file).history==123,"replace");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(temp);}
        System.out.println("PASS "+checks+" local social checks.");
    }
}
