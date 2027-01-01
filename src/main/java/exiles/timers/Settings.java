package exiles.timers;

import java.nio.file.*;
import java.io.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

/** The place is null until the player drags the timers. The size is in percent. */
public record Settings(String corner, int warning, Set<Feature> disabled, TimerPlace place, int size, Card card, Reconnect reconnect) {
    /** The panel of the item list. The place is null until the player drags it. */
    public record Card(TimerPlace place, int size) { public static final Card NORMAL = new Card(null, PanelSize.NORMAL); }
    /** Joining again by itself after the server closes, and how many seconds to wait first. */
    public record Reconnect(boolean on, int seconds) {
        public static final Reconnect NORMAL = new Reconnect(false, 30);
        static Reconnect parse(String on, String seconds) {
            int wait = NORMAL.seconds;
            try { if (seconds != null) wait = Math.clamp(Integer.parseInt(seconds.strip()), 5, 3600); } catch (NumberFormatException ignored) {}
            return new Reconnect("true".equals(on), wait);
        }
    }
    public enum Feature { HUD, GROTTO, OCEANIC, ANUBIS, MAGMA, SANCTUM, DESPAIR, ITEM_BROWSER, BROWSER_IN_MENUS, CRAFT_HUD, CRAFT_NAMES, JOIN_BUTTON, MAP_KEY, WIKI_KEY, ITEM_KEY, AH_KEY, AUCTION_LISTS, QUICK_BUY, LISTING_CHECK, SALE_NOTICE, PIN_IMPORT, NAVIGATE, SHARED_BOOK, MAP_LOCATION, KEEP_PAGE_FULLSCREEN, GUIDE_ARROW, GUIDE_BEAM, PATH_GROUND, PATH_MAP, OWN_MAP, OTHER_MAP, MAP_CAVES, KEEP_SETTINGS,
        // Pin categories in Xaero's Minimap. Charted keeps its own in the waypoint book.
        XAERO_MINES, XAERO_SPECIAL, XAERO_HOSTILE, XAERO_SAFE, XAERO_BOSS, XAERO_NPC, XAERO_FLIGHT, XAERO_PORTAL, XAERO_SPAWN, XAERO_CRAFTING, XAERO_CAMPFIRE }
    public Settings { disabled=Set.copyOf(disabled); }
    public boolean enabled(Feature f){return !disabled.contains(f);}
    public Settings withCorner(String value){return new Settings(value,warning,disabled,null,size,card,reconnect);}
    public Settings withPlace(TimerPlace value){return new Settings(value.corner(),warning,disabled,value,size,card,reconnect);}
    public Settings withSize(int value){return new Settings(corner,warning,disabled,place,value,card,reconnect);}
    public Settings withCard(Card value){return new Settings(corner,warning,disabled,place,size,value,reconnect);}
    public Settings withReconnect(Reconnect value){return new Settings(corner,warning,disabled,place,size,card,value);}
    public String position(){return place==null?corner:"custom";}
    public Settings withWarning(int value){return new Settings(corner,value,disabled,place,size,card,reconnect);}
    public Settings toggle(Feature f){
        Set<Feature> next=new HashSet<>(disabled);
        if(!next.remove(f))next.add(f);
        return new Settings(corner,warning,next,place,size,card,reconnect);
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
                    return new Settings(corner, warning, disabled, TimerPlace.parse(corner, props.getProperty("place")), PanelSize.parse(props.getProperty("size")),
                            new Card("top-right".equals(props.getProperty("cardCorner")) || "top-left".equals(props.getProperty("cardCorner"))
                                    ? TimerPlace.parse(props.getProperty("cardCorner"), props.getProperty("cardPlace")) : null, PanelSize.parse(props.getProperty("cardSize"))),
                            Reconnect.parse(props.getProperty("reconnect"), props.getProperty("reconnectSeconds")));
                }
            } catch (IOException | IllegalArgumentException e) {
                System.getLogger("Exiles timers").log(System.Logger.Level.WARNING, "Could not read timer settings", e);
            }
        }
        return new Settings("top-left", 30,Set.of(),null,PanelSize.NORMAL,Card.NORMAL,Reconnect.NORMAL);
    }

    public void save() throws IOException {
        Properties props = new Properties();
        props.setProperty("corner", corner);
        props.setProperty("warningMinutes", Integer.toString(warning));
        if (place != null) props.setProperty("place", place.save());
        if (size != PanelSize.NORMAL) props.setProperty("size", Integer.toString(size));
        if (card.place() != null) {
            props.setProperty("cardCorner", card.place().corner());
            props.setProperty("cardPlace", card.place().save());
        }
        if (card.size() != PanelSize.NORMAL) props.setProperty("cardSize", Integer.toString(card.size()));
        if (!reconnect.equals(Reconnect.NORMAL)) {
            props.setProperty("reconnect", Boolean.toString(reconnect.on()));
            props.setProperty("reconnectSeconds", Integer.toString(reconnect.seconds()));
        }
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
