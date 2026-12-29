package exiles.timers;

import java.nio.file.*;
import java.io.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

/** The place is null until the player drags the timers. */
public record Settings(String corner, int warning, Set<Feature> disabled, TimerPlace place) {
    public enum Feature { HUD, GROTTO, OCEANIC, MAP_KEY, WIKI_KEY, ITEM_KEY, AH_KEY, PIN_IMPORT, NAVIGATE, SHARED_BOOK, MAP_LOCATION, KEEP_PAGE_FULLSCREEN, GUIDE_ARROW, GUIDE_BEAM,
        // Pin categories in Xaero's Minimap. Charted keeps its own in the waypoint book.
        XAERO_MINES, XAERO_SPECIAL, XAERO_HOSTILE, XAERO_SAFE, XAERO_BOSS, XAERO_NPC, XAERO_FLIGHT, XAERO_PORTAL, XAERO_SPAWN }
    public Settings { disabled=Set.copyOf(disabled); }
    public boolean enabled(Feature f){return !disabled.contains(f);}
    public Settings withCorner(String value){return new Settings(value,warning,disabled,null);}
    public Settings withPlace(TimerPlace value){return new Settings(value.corner(),warning,disabled,value);}
    public String position(){return place==null?corner:"custom";}
    public Settings withWarning(int value){return new Settings(corner,value,disabled,place);}
    public Settings toggle(Feature f){
        Set<Feature> next=new HashSet<>(disabled);
        if(!next.remove(f))next.add(f);
        return new Settings(corner,warning,next,place);
    }
    public static final List<String> CORNERS = List.of("top-left", "top-right", "bottom-left", "bottom-right");
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("exiles-timers.properties");
    public static Settings active = load();
    public static final boolean SHARED_AT_START=active.enabled(Feature.SHARED_BOOK);

    private static Settings load() {
        Properties props = new Properties();
        if (Files.isRegularFile(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                props.load(reader);
                String corner = props.getProperty("corner");
                int warning = Integer.parseInt(props.getProperty("warningMinutes"));
                if (CORNERS.contains(corner) && warning >= -1 && warning <= 300) {
                    var disabled=EnumSet.noneOf(Feature.class);
                    for(var f:Feature.values())if("false".equals(props.getProperty(f.name())))disabled.add(f);
                    return new Settings(corner, warning, disabled, TimerPlace.parse(corner, props.getProperty("place")));
                }
            } catch (IOException | IllegalArgumentException e) {
                System.getLogger("Exiles timers").log(System.Logger.Level.WARNING, "Could not read timer settings", e);
            }
        }
        return new Settings("top-left", 30,Set.of(),null);
    }

    public void save() throws IOException {
        Properties props = new Properties();
        props.setProperty("corner", corner);
        props.setProperty("warningMinutes", Integer.toString(warning));
        if (place != null) props.setProperty("place", place.save());
        for(var f:disabled)props.setProperty(f.name(),"false");
        Path tmp = Files.createTempFile(FILE.getParent(), "exiles-timers-", ".tmp");
        try {
            try (Writer out = Files.newBufferedWriter(tmp)) { props.store(out, "Exiles mine timers"); }
            try { Files.move(tmp, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING); }
            active = this;
        } finally { Files.deleteIfExists(tmp); }
    }
}
