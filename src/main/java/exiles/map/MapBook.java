package exiles.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import exiles.timers.PanelSize;
import exiles.timers.TimerPlace;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;

/** The player's own waypoints and how the map and minimap look, kept in one file. */
public final class MapBook {
    /** The colour is RGB. A death point is made by the mod itself. The icon is one of Markers.CHOICES, or null for the usual pin. */
    public record Point(String name, int x, int y, int z, int color, boolean death, String icon) {
        public Point(String name, int x, int y, int z, int color, boolean death) { this(name, x, y, z, color, death, null); }
        boolean at(int x, int y, int z) { return this.x == x && this.y == y && this.z == z; }
    }

    /** Written as it is, so only simple fields. */
    static final class Data {
        boolean minimap = true, round, tilted, turning, coordinates = true, pins = true;
        /** Whether the player is shown as the head of their skin instead of an arrow. */
        boolean head;
        /** Whether one can look through the trees when the large map in 3D is close. */
        boolean clearLeaves = true;
        /** Whether the large map in 3D is drawn with larger blocks while it moves, which is less work for the graphics card. */
        boolean simple;
        String corner, place;
        int size = PanelSize.NORMAL;
        /** Interface pixels for each block. */
        double zoom = 1.5;
        boolean worldTilted = true, layersOpen = true;
        Set<String> hidden = new TreeSet<>();
        List<Point> points = new ArrayList<>();
        Point destination;
        /** The groups that Charted showed before the player chose our map, or null. */
        List<String> chartedGroups;
        /** Minutes before an Elder Mine opens at which it becomes the destination. 0 is never. */
        int mineMinutes;
    }
    static final String OWN = "own";
    private static final int DEATHS = 3;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("exileutilities-map.json");
    static Data data = load();
    /** Goes up with every change, for lists that are made from this. */
    static int version;
    private static boolean unsaved;

    private MapBook() {}

    private static Data load() {
        if (Files.isRegularFile(FILE)) {
            try {
                var read = GSON.fromJson(Files.readString(FILE), Data.class);
                if (read != null) return checked(read);
            } catch (IOException | JsonParseException e) {
                System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not read the map settings", e);
                // Do not write over waypoints that a person may still be able to repair.
                try { Files.copy(FILE, FILE.resolveSibling("exileutilities-map.damaged.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) {}
            }
        }
        return new Data();
    }
    static Data checked(Data read) {
        if (read.hidden == null) read.hidden = new TreeSet<>();
        read.points = read.points == null ? new ArrayList<>() : new ArrayList<>(read.points);
        read.points.removeIf(p -> p == null || p.name() == null);
        read.size = PanelSize.of(read.size);
        read.zoom = Double.isFinite(read.zoom) ? Math.clamp(read.zoom, Minimap.ZOOMS[0], Minimap.ZOOMS[Minimap.ZOOMS.length - 1]) : 1.5;
        read.mineMinutes = Math.clamp(read.mineMinutes, 0, 60);
        return read;
    }
    /** Marks a change that is written soon after, so that dragging does not write all the time. */
    static void changed() { version++; unsaved = true; }
    /** Returns an empty string on success. */
    static String save() {
        version++;
        try {
            SafeFile.write(FILE, out -> out.write(GSON.toJson(data).getBytes(StandardCharsets.UTF_8)));
            unsaved = false;
            return "";
        } catch (IOException e) {
            System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not save the map settings", e);
            return "Could not save the map settings.";
        }
    }
    static void saveChanges() { if (unsaved) save(); }

    static TimerPlace place() { return data.corner == null ? null : TimerPlace.parse(data.corner, data.place); }
    static void place(TimerPlace place) {
        data.corner = place == null ? null : place.corner();
        data.place = place == null ? null : place.save();
    }

    public static int mineMinutes() { return data.mineMinutes; }
    public static String mineMinutes(int minutes) {
        data.mineMinutes = Math.clamp(minutes, 0, 60);
        return save();
    }

    /** Charted's groups step aside for our map, and come back when the player returns to Charted. */
    public static List<String> chartedGroups() { return data.chartedGroups; }
    public static void chartedGroups(List<String> groups) {
        data.chartedGroups = groups;
        save();
    }

    /** The destination that no other map mod keeps, or null. */
    public static Point destination() { return data.destination; }
    public static void destination(Point next) {
        if (next == null && data.destination == null) return;
        data.destination = next;
        save();
    }

    /** Returns an empty string on success. */
    public static String add(Point point) {
        if (!point.death() && data.points.stream().anyMatch(p -> !p.death() && p.at(point.x(), point.y(), point.z()))) return "This coordinate already has a waypoint.";
        data.points.add(point);
        return save();
    }
    static final int PIN_COLOR = 0x66CABB;
    /** The name of the next quick pin. */
    static String nextPin() {
        int last = 0;
        for (var p : data.points) if (p.name().matches("Pin \\d{1,6}")) last = Math.max(last, Integer.parseInt(p.name().substring(4)));
        return "Pin " + (last + 1);
    }
    /** Saves a waypoint at once and shows the player's own ones. */
    static String pin(String name, int x, int y, int z) {
        String error = add(new Point(name, x, y, z, PIN_COLOR, false));
        if (error.isEmpty() && !shown(OWN)) show(OWN, true);
        return error;
    }
    static String replace(Point old, Point next) {
        int at = data.points.indexOf(old);
        if (at < 0) return add(next);
        for (int i = 0; i < data.points.size(); i++) if (i != at && !data.points.get(i).death() && data.points.get(i).at(next.x(), next.y(), next.z())) return "This coordinate already has a waypoint.";
        data.points.set(at, next);
        return save();
    }
    static String remove(Point point) {
        data.points.remove(point);
        return save();
    }
    /** Puts a waypoint back where it was. */
    static String restore(Point point, int at) {
        data.points.add(Math.clamp(at, 0, data.points.size()), point);
        return save();
    }
    /** Keeps the last few places where the player died. */
    static void died(int x, int y, int z) {
        data.points.add(new Point("Death", x, y, z, 0xE8E8E8, true));
        var deaths = data.points.stream().filter(Point::death).toList();
        for (int i = 0; i < deaths.size() - DEATHS; i++) data.points.remove(deaths.get(i));
        save();
    }

    static boolean shown(String layer) { return !data.hidden.contains(layer); }
    static void show(String layer, boolean on) {
        if (on) data.hidden.remove(layer); else data.hidden.add(layer);
        save();
    }
}
