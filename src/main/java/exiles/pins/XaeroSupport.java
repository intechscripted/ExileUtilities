package exiles.pins;

import exiles.timers.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/** Guards every call into Xaero's mods, which are optional and may change between versions. */
public final class XaeroSupport {
    private static final boolean MINIMAP = FabricLoader.getInstance().isModLoaded("xaerominimap");
    private static final boolean WORLD_MAP = FabricLoader.getInstance().isModLoaded("xaeroworldmap");
    private static final String INCOMPATIBLE = "This version of Xaero's Minimap is not supported. Update it and ExileUtilities.";
    private static boolean minimapBroken, mapBroken, hudBroken, pathAdded;

    private XaeroSupport() {}

    public static boolean available() { return MINIMAP && !minimapBroken; }
    static boolean mapAvailable() { return WORLD_MAP && !mapBroken; }

    public static void register() {
        verifyPlayerLock();
        if (WORLD_MAP) ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pathAdded) return;
            try { pathAdded = exiles.paths.XaeroPathLayer.add(); }
            catch (LinkageError e) { pathAdded = true; log(e); }
        });
        if (!MINIMAP) return;
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (available()) minimap(() -> { XaeroPins.tick(mc); return ""; });
        });
    }

    /** Loads the locked classes now, so an unsupported version stops at startup instead of showing players. */
    private static void verifyPlayerLock() {
        var locked = new ArrayList<String>();
        if (MINIMAP) locked.addAll(List.of("xaero.hud.minimap.radar.state.RadarList", "xaero.hud.minimap.player.tracker.PlayerTrackerMinimapElementCollector"));
        if (WORLD_MAP) locked.add("xaero.map.radar.tracker.PlayerTrackerMapElementCollector");
        try { for (String name : locked) Class.forName(name, false, XaeroSupport.class.getClassLoader()); }
        catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            throw new IllegalStateException("The ExileUtilities player map lock does not support this version of Xaero's Minimap or World Map. Use Minimap 26.6.4 and World Map 1.47.5, or launch without them.", e);
        }
    }

    static Settings.Feature feature(String layer) {
        return Settings.Feature.valueOf("XAERO_" + layer.toUpperCase(Locale.ROOT));
    }

    static String select(MapSupport.Destination target) {
        return minimap(() -> XaeroPins.select(target));
    }

    /** Null when the minimap is not shown. */
    static TimerSpot.Box minimapBox() {
        if (!available() || hudBroken || MapSupport.own()) return null;
        try { return XaeroHud.minimap(); }
        catch (LinkageError e) { hudBroken = true; log(e); return null; }
    }

    /** Returns an empty string on success. */
    static String cancel() {
        return minimap(XaeroPins::cancel);
    }

    /** Takes away the destinations that this mod made. */
    static void forgetDestination() { minimap(XaeroPins::forgetDestination); }

    static String chat(String name, int x, int y, int z, int color, boolean permanent) {
        return minimap(() -> XaeroPins.chat(name, x, y, z, color, permanent));
    }

    static String open(int x, int z) {
        try { return XaeroMap.open(x, z); }
        catch (LinkageError e) {
            mapBroken = true;
            log(e);
            return "This version of Xaero's World Map is not supported. Update it and ExileUtilities.";
        }
    }

    /** Xaero's World Map caches its waypoints until it is told that they changed. */
    static void refresh() {
        if (!available() || !mapAvailable()) return;
        try { XaeroMap.refreshWaypoints(); }
        catch (LinkageError e) { mapBroken = true; log(e); }
    }

    private static String minimap(Supplier<String> action) {
        try { return action.get(); }
        catch (LinkageError e) {
            minimapBroken = true;
            DestinationGuide.show(java.util.List.of());
            log(e);
            return INCOMPATIBLE;
        }
    }

    private static void log(Throwable e) {
        System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Turned off an incompatible Xaero integration", e);
    }
}
