package exiles.social;

import java.util.*;
import java.util.regex.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.*;
import net.minecraft.world.entity.EntityTypes;

public final class ChatFacts {
    static final String NAME="\\.?[A-Za-z0-9_]{1,16}";
    static final Pattern PROFILE=Pattern.compile("^/(?:profile|msg) ("+NAME+") ?$");
    static final Pattern USER=Pattern.compile(NAME);
    static final String N="(-?\\d{1,8})";
    static final Pattern XYZ=Pattern.compile("(?i)(?<![\\w.-])x\\s*:\\s*"+N+"\\s*[,;]?\\s*(?:y\\s*:\\s*"+N+"\\s*[,;]?\\s*)?z\\s*:\\s*"+N+"(?![\\w.])");
    static final Pattern TRIPLE=Pattern.compile("(?<![\\w$.,-])"+N+"(\\s*,\\s*|\\s+)"+N+"(?:\\s*,\\s*|\\s+)"+N+"(?![\\w.,])");
    record Point(int x,Integer y,int z){
        String text(){return y==null?"X: "+x+" Z: "+z:x+" "+y+" "+z;}
    }
    record Hit(int from,int to,Point point){}
    static List<Hit> points(String s){
        if(s.length()>4096)return List.of();
        var result=new ArrayList<Hit>();var m=XYZ.matcher(s);
        while(m.find())point(result,m.start(),m.end(),m.group(1),m.group(2),m.group(3));
        m=TRIPLE.matcher(s);
        while(m.find()){
            if(m.group().matches("[0-9]{1,3}(?:,[0-9]{3}){2}"))continue;
            String before=s.substring(0,m.start()).stripTrailing().toLowerCase(Locale.ROOT);
            String after=s.substring(m.end()).stripLeading().toLowerCase(Locale.ROOT);
            boolean cue=before.matches("(?s).*\\b(at|coords?|coordinates|location|position|meet|here)\\s*[:=]?$");
            boolean standalone=before.isEmpty() && after.isEmpty();
            if(!cue&&!standalone)continue;
            if(after.matches("^(gems?|shards?|damage|coins?|each|hp|xp)\\b.*"))continue;
            point(result,m.start(),m.end(),m.group(1),m.group(3),m.group(4));
        }
        result.sort(Comparator.comparingInt(Hit::from));return result;
    }
    private static void point(List<Hit> out,int from,int to,String xs,String ys,String zs){
        int x=Integer.parseInt(xs),z=Integer.parseInt(zs);Integer y=ys==null?null:Integer.valueOf(ys);
        if(Math.abs(x)<=30000000&&Math.abs(z)<=30000000&&(y==null||y>=-64&&y<=319)&&out.stream().noneMatch(h->h.from<to&&h.to>from))
            out.add(new Hit(from,to,new Point(x,y,z)));
    }
    public record Person(String name,UUID uuid){
        String key(){return uuid==null?"name:"+name.toLowerCase(Locale.ROOT):"uuid:"+uuid;}
    }
    static Person online(String name){
        var net=Minecraft.getInstance().getConnection();if(net==null||!USER.matcher(name).matches())return null;
        var info=net.getPlayerInfoIgnoreCase(name);if(info==null)return null;
        var p=info.getProfile();return new Person(p.name(),p.id());
    }
    static Person verified(Style style,String span){
        String text=span.strip();
        if(text.endsWith(":"))text=text.substring(0,text.length()-1);
        if(!USER.matcher(text).matches())return null;
        if(style.getHoverEvent() instanceof HoverEvent.ShowEntity h && h.entity().type==EntityTypes.PLAYER){
            var p=online(text);if(p!=null&&p.uuid.equals(h.entity().uuid))return p;
        }
        String command=style.getClickEvent() instanceof ClickEvent.RunCommand r?r.command():
                style.getClickEvent() instanceof ClickEvent.SuggestCommand a?a.command():"";
        Matcher m=PROFILE.matcher(command);
        return m.matches()&&m.group(1).equalsIgnoreCase(text)?online(text):null;
    }
    static String action(Component content,String caption){
        var actions=new ArrayList<String>();
        content.visitWithoutResult((s,t)->{if((t.strip().equalsIgnoreCase(caption)||("["+t.strip()+"]").equalsIgnoreCase(caption))&&s.getClickEvent() instanceof ClickEvent.RunCommand r)actions.add(r.command());return Optional.empty();},Style.EMPTY);
        return actions.size()==1?actions.getFirst():"";
    }
    static String category(GuiMessage msg,Person person,String prefix){
        if(msg.source()==GuiMessageSource.SYSTEM_CLIENT)return "Client";
        if(msg.content().getContents() instanceof TranslatableContents t &&
                Set.of("commands.message.display.incoming","commands.message.display.outgoing").contains(t.getKey()))return "Private";
        if(person!=null){
            String header=prefix.strip().toLowerCase(Locale.ROOT);
            if(header.matches("(?s).*\\[(guild|gc)]\\s*.*"))return "Guild";
            if(header.matches("(?s).*\\[(pm|dm|private)]\\s*.*"))return "Private";
            if(header.matches("(?s).*\\[(admin|moderator|staff|mod)]\\s*.*"))return "Staff";
            return "General";
        }
        if(msg.source()==GuiMessageSource.PLAYER)return "General";
        if(!action(msg.content(),"[Accept]").isEmpty())return "Requests";
        if(msg.content().getContents() instanceof TranslatableContents tr){
            String k=tr.getKey();
            if(k.startsWith("minebounds.event."))return "Events";
            if(k.startsWith("minebounds.announcement."))return "Announcements";
        }
        return "Server";
    }
}

