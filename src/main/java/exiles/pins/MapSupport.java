package exiles.pins;

import exiles.timers.Settings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Sends waypoints to every supported map mod that is installed. */
public final class MapSupport {
    public static final String REQUIRED = "Install Charted 0.4.2+26.4 or Xaero's Minimap to set a waypoint.";
    private static final String MAP_REQUIRED = "Install Charted 0.4.2+26.4 or Xaero's World Map to open the map here.";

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

    public static boolean available() {
        return ChartedSupport.available() || XaeroSupport.available();
    }

    /** The value the embedded map uses to label its waypoint button. */
    public static String installed() {
        boolean charted = ChartedSupport.available(), xaero = XaeroSupport.available();
        return charted && xaero ? "both" : charted ? "charted" : xaero ? "xaero" : "none";
    }

    public static String select(String payload) {
        if (!available()) return REQUIRED;
        if (!Settings.active.enabled(Settings.Feature.NAVIGATE)) return "Enable map navigation in /eu settings.";
        var target = Destination.parse(payload);
        var errors = new ArrayList<String>();
        if (ChartedSupport.available()) errors.add(MapPins.select(target));
        if (XaeroSupport.available()) errors.add(XaeroSupport.select(target));
        if (!errors.contains("")) return errors.getFirst();
        Minecraft.getInstance().keyboardHandler.setClipboard(target.x() + " " + target.y() + " " + target.z());
        return "Copied coordinates and set destination: " + target.name();
    }

    /** Returns a message starting with "Saved " when at least one map mod accepted the waypoint. */
    public static String chat(String name, int x, int y, int z, int color, boolean permanent) {
        if (!available()) return REQUIRED;
        if (!Settings.active.enabled(Settings.Feature.NAVIGATE)) return "Enable map navigation in settings.";
        if (name.isBlank() || name.length() > 80 || name.codePoints().anyMatch(Character::isISOControl)) return "Enter a short waypoint name.";
        var errors = new ArrayList<String>();
        if (ChartedSupport.available()) errors.add(MapPins.chat(name, x, y, z, color, permanent));
        if (XaeroSupport.available()) errors.add(XaeroSupport.chat(name, x, y, z, color, permanent));
        return errors.contains("") ? "Saved " + name : errors.getFirst();
    }

    /** Cancels the current destination in every map mod. Returns an empty string on success. */
    public static String cancel() {
        if (!available()) return REQUIRED;
        var errors = new ArrayList<String>();
        if (ChartedSupport.available()) errors.add(MapPins.cancel());
        if (XaeroSupport.available()) errors.add(XaeroSupport.cancel());
        return errors.contains("") ? "" : errors.getFirst();
    }

    /** Opens the first map that is ready. An empty result means that it opened. */
    public static String open(int x, int z) {
        String error = MAP_REQUIRED;
        if (ChartedSupport.available()) {
            error = MapPins.open(x, z);
            if (error.isEmpty()) return error;
        }
        return XaeroSupport.mapAvailable() ? XaeroSupport.open(x, z) : error;
    }

    public static List<String> categories() { return Places.categories(); }

    /** Null while the map mod is still loading. */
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
