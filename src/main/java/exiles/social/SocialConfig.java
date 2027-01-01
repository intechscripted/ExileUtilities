package exiles.social;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;

public final class SocialConfig {
    static final String[] CATEGORIES={"General","Staff","Guild","Private","Events","Requests","Announcements","Server","Client"};
    public boolean filters=true, alerts=true, tabs=true, notes=true, menu=true, coordinates=true, distance=true;
    public boolean allTimestamps, generalTimestamps;
    public boolean alertHidden=false, multipleAlerts=false;
    public String pinColor="55CBCD";
    public String protectedCategories="Staff, Guild, Private, Events, Requests, Announcements, Server";
    public int history=10000;
    /** False in files from when 100 messages were kept unless the player chose something else. */
    public boolean longHistory;
    public List<Rule> filterRules=new ArrayList<>(), alertRules=new ArrayList<>(), tabRules=new ArrayList<>();
    public Rule mentions=new Rule("Personal mentions","");
    public Map<String,Note> notebook=new LinkedHashMap<>();
    static final int MOST=50000;
    static final Gson JSON=new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    static SocialConfig active;
    static boolean unreadable;

    public static class Rule {
        public String id=UUID.randomUUID().toString(), name="", words="", except="", users="", excludedUsers="", categories="", color="89CFCC", sound="None";
        public boolean enabled=true, exact=false, route=false, banner=true, unfocused=false;
        public boolean timestamps;
        public int volume=60, cooldown=5;
        private transient String compiledFor;
        private transient Pattern include, exclude;
        public Rule(){}
        Rule(String title,String terms){name=title;words=terms;}
        boolean matches(String text,String user,String category){
            if(!enabled || !categories.isBlank()&&!has(categories,category)
                    ||has(excludedUsers,user)||!users.isBlank()&&!has(users,user)) return false;
            String key=words+"\n"+except+"\n"+exact;
            if(!key.equals(compiledFor)){
                include=pattern(words,exact);exclude=pattern(except,exact);compiledFor=key;
            }
            return (include==null || include.matcher(text).find())&&(exclude==null||!exclude.matcher(text).find());
        }
        static Pattern pattern(String csv,boolean exact){
            String terms=Arrays.stream(csv.split(",")).map(String::strip).filter(s->!s.isEmpty()).map(Pattern::quote)
                    .collect(java.util.stream.Collectors.joining("|"));
            if(terms.isEmpty())return null;
            String edge="[\\p{L}\\p{N}_]";
            return Pattern.compile((exact?"(?<!"+edge+")":"")+"(?:"+terms+")"+(exact?"(?!"+edge+")":""),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
        }
    }
    public static class Note {
        public String name="", text="", tags="";
        public long created, edited;
    }
    static boolean has(String csv,String value){
        return value!=null&&!value.isEmpty()&&Arrays.stream(csv.split(",")).anyMatch(s->s.strip().equalsIgnoreCase(value));
    }
    static String add(String csv,String value){return has(csv,value)?csv:csv.isBlank()?value:csv+", "+value;}
    boolean timestampsFor(String tab){
        if(!tabs)return false;
        if(SocialChat.ALL.equals(tab))return allTimestamps;
        if(SocialChat.GENERAL.equals(tab))return generalTimestamps;
        for(var rule:tabRules)if(rule.id.equals(tab))return rule.enabled&&rule.timestamps;
        return false;
    }
    static int color(String hex){try{return 0xff000000|Integer.parseInt(hex.replace("#",""),16)&0xffffff;}catch(RuntimeException e){return 0xff89cfcc;}}
    SocialConfig(){
        mentions.enabled=false;mentions.exact=true;mentions.sound="Chime";
        for(String s:List.of("Trading","Guild","Private Messages","Events")){
            var r=new Rule(s,"");if(s.equals("Trading")){r.words="WTB,WTS,buying,selling";r.exact=true;}
            else r.categories=s.equals("Private Messages")?"Private":s;
            tabRules.add(r);
        }
    }
    static Path path(){return FabricLoader.getInstance().getConfigDir().resolve("exileutilities-social.json");}
    public static SocialConfig get(){
        if(active!=null)return active;
        try{active=load(path());}
        catch(Exception e){unreadable=true;active=new SocialConfig();System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING,"Could not read social settings; original file retained.");}
        return active;
    }
    static SocialConfig load(Path p)throws IOException{
        if(!Files.exists(p)){var fresh=new SocialConfig();fresh.longHistory=true;return fresh;}
        try(var in=Files.newBufferedReader(p)){
            var cfg=Objects.requireNonNull(JSON.fromJson(in,SocialConfig.class));
            for(var list:List.of(cfg.filterRules,cfg.alertRules,cfg.tabRules,List.of(cfg.mentions))){
                for(var r:list){for(var s:List.of(r.id,r.words,r.name,r.except,r.users,r.excludedUsers,r.categories,r.color,r.sound))Objects.requireNonNull(s);
                    r.volume=Math.clamp(r.volume,0,100);r.cooldown=Math.clamp(r.cooldown,0,3600);}
            }
            for(var n:cfg.notebook.values())List.of(n.name,n.tags,n.text);
            List.of(cfg.protectedCategories,cfg.pinColor);
            if(!cfg.longHistory&&cfg.history==100)cfg.history=10000;
            cfg.longHistory=true;cfg.history=Math.clamp(cfg.history,10,MOST);return cfg;
        }
    }
    static void write(Path path,SocialConfig cfg)throws IOException{
        Files.createDirectories(path.getParent());Path tmp=Files.createTempFile(path.getParent(),"exile-social-",".tmp");
        try{
            try(var out=Files.newBufferedWriter(tmp)){JSON.toJson(cfg,out);}
            try{Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    static void save(){
        if(unreadable)throw new IllegalStateException("Repair or rename exileutilities-social.json before saving.");
        try{write(path(),get());}catch(IOException e){throw new IllegalStateException("Could not save local settings.");}
    }
}

