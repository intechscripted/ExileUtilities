package exiles.pins;

import exiles.map.MapBook;
import exiles.map.MapScreen;
import exiles.pages.MineBoundsWorld;
import exiles.timers.Settings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** One way in for every part of the mod that sets a waypoint or opens a map. It works alone and with every supported map mod. */
public final class MapSupport {
    private static final String TURNED_OFF = "Enable waypoints in /eu settings.", MAP_OFF = "Turn on the map in /eu settings.";

    record Destination(String name, int x, int y, int z) {
        static Destination parse(String payload) {
            if (payload.length() > 200) throw new IllegalArgumentException("Invalid map destination");
            var parts = payload.split("\t", -1);
            if (parts.length != 4) throw new IllegalArgumentException("Invalid map destination");
            String name = parts[3];
            int x = Integer.parseInt(parts[0]), y = Integer.parseInt(parts[1]), z = Integer.parseInt(parts[2]);
            if (name.isBlank() || name.length() > 120
                    || name.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == 0x2028 || c == 0x2029)
                    || Math.abs((long) x) > 30000000 || Math.abs((long) z) > 30000000 || Math.abs((long) y) > 4096)
                throw new IllegalArgumentException("Invalid map coordinates");
            return new Destination(name, x, y, z);
        }
    }

    private MapSupport() {}

    /** Another map mod that can take the place of our map. */
    public static boolean others() { return ChartedSupport.available() || XaeroSupport.available() || XaeroSupport.mapAvailable(); }
    /** One that has its own full map, which opens with M. */
    public static boolean worldMap() { return ChartedSupport.available() || XaeroSupport.mapAvailable(); }
    /** Whether our map is the one in use. Next to another map mod the player chooses between the two. */
    public static boolean own() { return !Settings.active.enabled(Settings.Feature.OTHER_MAP) && others() || Settings.active.enabled(Settings.Feature.OWN_MAP) && !others(); }
    /** Whether our map stands in for the other mod's right now. Other servers keep theirs. */
    public static boolean replaces() { return own() && others() && MineBoundsWorld.onServer(); }
    public static boolean charted() { return ChartedSupport.available() && !own(); }
    public static boolean xaero() { return XaeroSupport.available() && !own(); }
    /** For the settings. */
    public static String othersName() { return !ChartedSupport.available() ? "Xaero's" : XaeroSupport.available() || XaeroSupport.mapAvailable() ? "Other mods" : "Charted"; }

    /** Changes between our map and the other mod's. The destination comes along. */
    public static void switchMap() throws IOException {
        var target = DestinationGuide.current();
        MapBook.destination(null);
        if (ChartedSupport.available()) MapPins.forgetDestination();
        if (XaeroSupport.available()) XaeroSupport.forgetDestination();
        Settings.active.toggle(Settings.Feature.OTHER_MAP).save();
        reloadImport();
        if (target != null) lead(target.name(), target.x(), target.y(), target.z());
    }

    /** The value the embedded map uses to label its waypoint button. */
    public static String installed() {
        boolean charted = charted(), xaero = xaero();
        return charted && xaero ? "both" : charted ? "charted" : xaero ? "xaero" : "own";
    }

    /** Takes the coordinates and the name from a page or a list, and copies the coordinates as well. */
    public static String select(String payload) {
        var target = Destination.parse(payload);
        String error = lead(target);
        if (!error.isEmpty()) return error;
        Minecraft.getInstance().keyboardHandler.setClipboard(target.x() + " " + target.y() + " " + target.z());
        return "Copied coordinates and set destination: " + target.name();
    }
    /** Makes this place the destination. Returns an empty string on success. */
    public static String lead(String name, int x, int y, int z) { return lead(new Destination(name, x, y, z)); }
    private static String lead(Destination target) {
        if (!Settings.active.enabled(Settings.Feature.NAVIGATE)) return TURNED_OFF;
        if (!MineBoundsWorld.onServer()) return "Join Exiles to set a destination.";
        boolean taken = charted() && MapPins.select(target).isEmpty();
        taken |= xaero() && XaeroSupport.select(target).isEmpty();
        // Our own only steps in where no other map mod keeps it, so that there is never a second one.
        MapBook.destination(taken ? null : new MapBook.Point(target.name(), target.x(), target.y(), target.z(), 0xFFD36B, false));
        return "";
    }

    /** Returns a message starting with "Saved " when the waypoint was accepted. */
    public static String chat(String name, int x, int y, int z, int color, boolean permanent) {
        if (!Settings.active.enabled(Settings.Feature.NAVIGATE)) return TURNED_OFF;
        if (name.isBlank() || name.length() > 80 || name.codePoints().anyMatch(Character::isISOControl)) return "Enter a short waypoint name.";
        if (!MineBoundsWorld.onServer()) return "Join Exiles to save a waypoint.";
        var errors = new ArrayList<String>();
        if (charted()) errors.add(MapPins.chat(name, x, y, z, color, permanent));
        if (xaero()) errors.add(XaeroSupport.chat(name, x, y, z, color, permanent));
        var point = new MapBook.Point(name, x, y, z, color & 0xFFFFFF, false);
        if (permanent) errors.add(MapBook.add(point));
        else {
            MapBook.destination(errors.contains("") ? null : point);
            errors.add("");
        }
        return errors.contains("") ? "Saved " + name : errors.getFirst();
    }

    /** Cancels the current destination. Returns an empty string on success. */
    public static String cancel() {
        var errors = new ArrayList<String>();
        if (MapBook.destination() != null) {
            MapBook.destination(null);
            errors.add("");
        }
        if (charted()) errors.add(MapPins.cancel());
        if (xaero()) errors.add(XaeroSupport.cancel());
        return errors.contains("") ? "" : errors.isEmpty() ? "There is no destination to cancel." : errors.getFirst();
    }

    /** Opens the map at this place. An empty result means that it opened. */
    public static String open(int x, int z) {
        if (own()) {
            MapScreen.open(x, z);
            return "";
        }
        String error = others() ? "Install Xaero's World Map, or choose the ExileUtilities map in /eu settings." : MAP_OFF;
        if (ChartedSupport.available()) {
            error = MapPins.open(x, z);
            if (error.isEmpty()) return error;
        }
        return XaeroSupport.mapAvailable() ? XaeroSupport.open(x, z) : error;
    }

    /** For the map key and the command. */
    public static void openMap() {
        var mc = Minecraft.getInstance();
        if (own()) { MapScreen.open(); return; }
        // The chat closes after a command.
        mc.schedule(() -> {
            if (mc.player == null) return;
            String error = MineBoundsWorld.onServer() ? open(mc.player.getBlockX(), mc.player.getBlockZ()) : "Join Exiles to open its map.";
            if (!error.isEmpty()) mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(error));
        });
    }

    public static List<String> categories() { return Places.categories(); }

    /** Whether another map mod shows this group. Null while that mod is still loading. */
    public static Boolean categoryVisible(String name) {
        if (ChartedSupport.available()) {
            Boolean visible = MapPins.categoryVisible(name);
            if (visible != null || !XaeroSupport.available()) return visible;
        }
        return Settings.active.enabled(XaeroSupport.feature(Places.layer(name)));
    }

    public static void toggleCategory(String name) throws IOException {
        Boolean visible = categoryVisible(name);
        if (visible == null) throw new IllegalStateException("Wait for Charted to load.");
        // Both mods follow the state shown on the button, so they cannot drift apart.
        if (ChartedSupport.available() && MapPins.categoryVisible(name) != null) MapPins.showCategory(name, !visible);
        if (XaeroSupport.available()) {
            var feature = XaeroSupport.feature(Places.layer(name));
            if (Settings.active.enabled(feature) == visible) Settings.active.toggle(feature).save();
            XaeroSupport.refresh();
        }
    }

    public static void reloadImport() {
        if (ChartedSupport.available()) MapPins.reloadImport();
        XaeroSupport.refresh();
    }
}
