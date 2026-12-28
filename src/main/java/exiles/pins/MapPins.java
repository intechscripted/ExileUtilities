package exiles.pins;
import com.charted.client.map.MapManager;
import com.charted.client.waypoint.Waypoints;
import com.charted.waypoint.*;
import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;

public final class MapPins {
    record Location(String id,String name,String layer,int x,int y,int z) {}
    private static final Map<String,String> GROUPS=Map.of("mines","Mines","special","Special Mines","hostile","Hostile Camps",
            "safe","Safe Camps","boss","Bosses","npc","NPCs & Shops","flight","Flight Points","portal","Portals","spawn","Spawn");
    private static final Map<String,Integer> COLORS=Map.of("mines",0x75BA75,"special",0xAE8AE5,"hostile",0xDA6D55,
            "safe",0x67BAC4,"boss",0xBA74CB,"npc",0xE2B968,"flight",0x85B9ED,"portal",0x947AD6,"spawn",0xF2D889);
    static final List<Location> PLACES=load();
    private static WaypointBook last;
    private static boolean groupViewInitialized;
    private static final String DIM="minecraft:overworld";
    private static final String PREFIX="exileutilities:map/";
    private static final String TARGET="exileutilities:destination";

    private static List<Location> load(){
        try(var in=new InputStreamReader(Objects.requireNonNull(MapPins.class.getResourceAsStream("/exiles-locations.json")), StandardCharsets.UTF_8)){
            return List.of(new Gson().fromJson(in, Location[].class));
        } catch(IOException e){throw new UncheckedIOException(e);}
    }

    private static WaypointBook current(){
        var mc=Minecraft.getInstance();
        var server=mc.getCurrentServer();
        if(mc.player==null || server==null || !server.ip.matches("(?i)play\\.minebounds\\.com(?::[0-9]+)?") || Waypoints.sandboxed())return null;
        var dir=MapManager.worldDir();
        if(dir==null || dir.getParent()==null || !dir.getParent().endsWith("mp_play.minebounds.com"))return null;
        var book=Waypoints.book();
        return book==null || book.broken() || book.newer()?null:book;
    }
    public static void sync(){
        var book=current();
        if(book!=last && book!=null){
            if(exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.PIN_IMPORT) && importInto(book)>0)Waypoints.changed();
            initializeGroupView(Waypoints.FOLDED);
        }
        last=book;
    }
    public static void reloadImport(){last=null;}
    public static List<String> categories(){return GROUPS.values().stream().sorted().toList();}
    public static Boolean categoryVisible(String name){
        var book=current();return book==null?null:book.groupShown(groupName(name));
    }
    public static void toggleCategory(String name){
        var book=current();
        if(book==null)throw new IllegalStateException("Wait for Charted to load.");
        String group=groupName(name);
        book.showGroup(group,!book.groupShown(group));Waypoints.changed();
    }
    static void initializeGroupView(Set<String> folded){
        if(groupViewInitialized)return;
        // Both Charted lists share this set. Seed it once so a lobby hop respects expanded groups.
        for(String category:GROUPS.values())folded.add(groupName(category));
        groupViewInitialized=true;
    }
    private static String groupName(String category){return "Exiles · "+category;}
    static int importInto(WaypointBook book){
        int added=0;
        for(var loc:PLACES){
            String origin=PREFIX+loc.id();
            if(book.hasOrigin(origin))continue;
            var w=new Waypoint(loc.name(),loc.x(),loc.y(),loc.z(),DIM,COLORS.get(loc.layer()),Waypoint.Kind.MANUAL,System.currentTimeMillis()/1000);
            w.origin=origin;
            w.id=UUID.nameUUIDFromBytes(origin.getBytes(StandardCharsets.UTF_8)).toString();
            w.group=groupName(GROUPS.get(loc.layer()));
            style(w);book.add(w);added++;
        }
        return added;
    }
    private static void style(Waypoint w){w.range=100;w.beam=60;w.hidden=false;w.shared=false;w.apart=true;}
    static Waypoint destination(WaypointBook book,String name,int x,int y,int z){
        var old=book.byOrigin(TARGET);
        if(old!=null)book.forget(old.id);
        var w=new Waypoint(name,x,y,z,DIM,0xFFD36B,Waypoint.Kind.TEMPORARY,System.currentTimeMillis()/1000);
        w.origin=TARGET;w.group="Exiles · Navigation";style(w);return book.add(w);
    }
    public static String chat(String name,int x,int y,int z,int color,boolean permanent,boolean open){
        var book=current();
        if(book==null)return "Wait for the Exiles waypoint book to load.";
        var mc=Minecraft.getInstance();String dim=mc.level.dimension().identifier().toString();
        if(open){com.charted.client.map.WorldMapScreen.openAt(dim,x,z);return "";}
        if(!exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.NAVIGATE))return "Enable map navigation in settings.";
        if(name.isBlank()||name.length()>80||name.codePoints().anyMatch(Character::isISOControl))return "Enter a short waypoint name.";
        String origin="exileutilities:chat/"+(permanent?dim+"/"+x+"/"+y+"/"+z:"temporary");
        var old=book.byOrigin(origin);
        if(old!=null&&permanent)return "This coordinate already has a chat waypoint.";
        if(old!=null)book.forget(old.id);
        var w=new Waypoint(name,x,y,z,dim,color&0xffffff,permanent?Waypoint.Kind.MANUAL:Waypoint.Kind.TEMPORARY,System.currentTimeMillis()/1000);
        w.origin=origin;w.group=groupName("Chat");style(w);book.add(w);Waypoints.changed();
        if(!permanent)Waypoints.lead(w);return "Saved "+name;
    }
    public static String select(String payload){
        if(!exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.NAVIGATE))return "Enable map navigation in /eu settings.";
        var book=current();
        if(book==null)return "Join Exiles and wait for Charted to load.";
        if(payload.length()>200)throw new IllegalArgumentException("Invalid map destination");
        var parts=payload.split("\t",-1);
        if(parts.length!=4)throw new IllegalArgumentException("Invalid map destination");
        String name=parts[3];
        int x=Integer.parseInt(parts[0]), y=Integer.parseInt(parts[1]), z=Integer.parseInt(parts[2]);
        if(name.isBlank()||name.length()>120||name.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||c==0x2028||c==0x2029)||Math.abs((long)x)>30000000||Math.abs((long)z)>30000000||Math.abs((long)y)>4096)
            throw new IllegalArgumentException("Invalid map coordinates");
        var w=destination(book,name,x,y,z);Waypoints.changed();Waypoints.lead(w);
        Minecraft.getInstance().keyboardHandler.setClipboard(x+" "+y+" "+z);
        return "Copied coordinates and set destination: "+name;
    }
}
