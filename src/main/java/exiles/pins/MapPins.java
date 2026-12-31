package exiles.pins;
import com.charted.client.map.MapManager;
import com.charted.client.waypoint.Waypoints;
import com.charted.waypoint.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;

public final class MapPins {
    private static WaypointBook last;
    private static boolean groupViewInitialized;
    private static final String DIM="minecraft:overworld";
    private static final String PREFIX="exileutilities:map/";
    private static final String TARGET="exileutilities:destination";
    private static final String CHAT="exileutilities:chat/temporary";
    private static final Arrival ARRIVAL=new Arrival();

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
            if(!MapSupport.own() && exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.PIN_IMPORT) && importInto(book)>0)Waypoints.changed();
            initializeGroupView(Waypoints.FOLDED);
        }
        last=book;
        if(book!=null)stepAside(book,MapSupport.own());
        // Our own map keeps the destination. One that was left here would stay on the screen for good.
        if(MapSupport.own())forgetDestination();
        arrive(book);
        DestinationGuide.showCharted(guided(book));
    }
    private static void arrive(WaypointBook book){
        var mc=Minecraft.getInstance();
        if(book==null || MapSupport.own() || mc.level==null || exiles.pages.MineBoundsWorld.lobby(mc.level))return;
        for(var w:arrive(book,ARRIVAL,mc.level.dimension().identifier().toString(),mc.player.getX(),mc.player.getZ())){
            if(Waypoints.leading(w))Waypoints.stopLeading();
            book.forget(w.id);Waypoints.changed();
            DestinationGuide.arrived(w.name);
        }
    }
    /** Our own destinations that the player has just come to. Charted ignores the height as well. */
    static List<Waypoint> arrive(WaypointBook book,Arrival arrival,String dim,double x,double z){
        var reached=new ArrayList<Waypoint>();
        var pins=new ArrayList<Waypoint>();
        for(String origin:List.of(TARGET,CHAT)){
            var w=book.byOrigin(origin);
            if(w==null || !dim.equals(w.dimension))continue;
            pins.add(w);
            if(arrival.reached(w,w.x+.5-x,0,w.z+.5-z))reached.add(w);
        }
        arrival.keep(pins);
        return reached;
    }
    private static DestinationGuide.Target guided(WaypointBook book){
        var level=Minecraft.getInstance().level;
        if(book==null || MapSupport.own() || level==null || exiles.pages.MineBoundsWorld.lobby(level))return null;
        var w=Waypoints.leading();
        if(w==null || !level.dimension().identifier().toString().equals(w.dimension))return null;
        return new DestinationGuide.Target(w.name,w.x,w.y==null?Minecraft.getInstance().player.getBlockY():w.y,w.z,0xFF000000|w.color);
    }
    /** Returns an empty string on success. */
    static String cancel(){
        var book=current();
        if(book==null)return "Join Exiles and wait for Charted to load.";
        var w=Waypoints.leading();
        if(w==null)return "There is no destination to cancel.";
        Waypoints.stopLeading();
        // Only remove temporary waypoints that ExileUtilities made.
        if(w.kind==Waypoint.Kind.TEMPORARY && w.origin!=null && w.origin.startsWith("exileutilities:")){book.forget(w.id);Waypoints.changed();}
        return "";
    }
    /** Hides the imported groups while our map is in use, and shows the same ones again afterwards. */
    private static void stepAside(WaypointBook book,boolean aside){
        if(aside==(exiles.map.MapBook.chartedGroups()!=null))return;
        if(aside){
            var shown=Places.categories().stream().filter(c->book.groupShown(groupName(c))).toList();
            exiles.map.MapBook.chartedGroups(shown);
            for(var c:shown)book.showGroup(groupName(c),false);
        }else{
            for(var c:exiles.map.MapBook.chartedGroups())book.showGroup(groupName(c),true);
            exiles.map.MapBook.chartedGroups(null);
        }
        Waypoints.changed();
    }
    /** Takes away the destinations that this mod made. */
    static void forgetDestination(){
        var book=current();
        if(book==null)return;
        boolean any=false;
        for(String origin:List.of(TARGET,CHAT)){
            var w=book.byOrigin(origin);
            if(w==null)continue;
            if(Waypoints.leading(w))Waypoints.stopLeading();
            book.forget(w.id);any=true;
        }
        if(any)Waypoints.changed();
    }
    public static void reloadImport(){last=null;}
    public static Boolean categoryVisible(String name){
        var book=current();return book==null?null:book.groupShown(groupName(name));
    }
    static void showCategory(String name,boolean visible){
        var book=current();
        if(book==null)throw new IllegalStateException("Wait for Charted to load.");
        String group=groupName(name);
        book.showGroup(group,visible);Waypoints.changed();
    }
    static void initializeGroupView(Set<String> folded){
        if(groupViewInitialized)return;
        // Both Charted lists share this set. Seed it once so a lobby hop respects expanded groups.
        for(String category:Places.GROUPS.values())folded.add(groupName(category));
        groupViewInitialized=true;
    }
    private static String groupName(String category){return "Exiles · "+category;}
    static int importInto(WaypointBook book){
        int added=0;
        for(var loc:Places.ALL){
            String origin=PREFIX+loc.id();
            if(book.hasOrigin(origin))continue;
            var w=new Waypoint(loc.name(),loc.x(),loc.y(),loc.z(),DIM,Places.COLORS.get(loc.layer()),Waypoint.Kind.MANUAL,System.currentTimeMillis()/1000);
            w.origin=origin;
            w.id=UUID.nameUUIDFromBytes(origin.getBytes(StandardCharsets.UTF_8)).toString();
            w.group=groupName(Places.GROUPS.get(loc.layer()));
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
    static String open(int x,int z){
        if(current()==null)return "Wait for the Exiles waypoint book to load.";
        com.charted.client.map.WorldMapScreen.openAt(Minecraft.getInstance().level.dimension().identifier().toString(),x,z);return "";
    }
    /** Returns an empty string on success. */
    static String chat(String name,int x,int y,int z,int color,boolean permanent){
        var book=current();
        if(book==null)return "Wait for the Exiles waypoint book to load.";
        var mc=Minecraft.getInstance();String dim=mc.level.dimension().identifier().toString();
        String origin=permanent?"exileutilities:chat/"+dim+"/"+x+"/"+y+"/"+z:CHAT;
        var old=book.byOrigin(origin);
        if(old!=null&&permanent)return "This coordinate already has a chat waypoint.";
        if(old!=null)book.forget(old.id);
        var w=new Waypoint(name,x,y,z,dim,color&0xffffff,permanent?Waypoint.Kind.MANUAL:Waypoint.Kind.TEMPORARY,System.currentTimeMillis()/1000);
        w.origin=origin;w.group=groupName("Chat");style(w);book.add(w);Waypoints.changed();
        if(!permanent)Waypoints.lead(w);return "";
    }
    /** Returns an empty string on success. */
    static String select(MapSupport.Destination target){
        var book=current();
        if(book==null)return "Join Exiles and wait for Charted to load.";
        var w=destination(book,target.name(),target.x(),target.y(),target.z());Waypoints.changed();Waypoints.lead(w);
        return "";
    }
}
