package exiles.pins;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The bundled Exiles world-map locations, independent of any map mod. */
public final class Places {
    /** A level of 0 is unknown. */
    public record Mob(String name, int count, int level) {}
    /** The rarity counts from Common, 0, to Hyper Rare, 4. */
    public record Drop(String item, int rarity) {}
    /** The type and sub are short texts such as "Shop" and "Blacksmith". Flights are the ids of other places. */
    public record Location(String id, String name, String layer, int x, int y, int z, String icon, String type, String sub,
                           List<Mob> mobs, List<String> blocks, List<String> flights, List<Drop> drops) {}

    /** The order of the official map. */
    public static final List<String> LAYERS = List.of("mines", "special", "hostile", "safe", "boss", "crafting", "campfire", "npc", "flight", "portal", "spawn");
    public static final Map<String, String> GROUPS = Map.ofEntries(Map.entry("mines", "Mines"), Map.entry("special", "Special Mines"), Map.entry("hostile", "Hostile Camps"),
            Map.entry("safe", "Safe Camps"), Map.entry("boss", "Bosses"), Map.entry("crafting", "Runed Crafting Tables"), Map.entry("campfire", "Runed Campfires"),
            Map.entry("npc", "NPCs & Shops"), Map.entry("flight", "Flight Points"), Map.entry("portal", "Portals"), Map.entry("spawn", "Spawn"));
    /** RGB. */
    public static final Map<String, Integer> COLORS = Map.ofEntries(Map.entry("mines", 0x75BA75), Map.entry("special", 0xAE8AE5), Map.entry("hostile", 0xDA6D55),
            Map.entry("safe", 0x67BAC4), Map.entry("boss", 0xBA74CB), Map.entry("crafting", 0xC79A62), Map.entry("campfire", 0xE88A3C),
            Map.entry("npc", 0xE2B968), Map.entry("flight", 0x85B9ED), Map.entry("portal", 0x947AD6), Map.entry("spawn", 0xF2D889));
    public static final List<Location> ALL = load();
    private static final Map<String, Location> BY_ID = new HashMap<>();
    static { for (var place : ALL) BY_ID.put(place.id(), place); }

    private Places() {}

    private static List<Location> load() {
        try (var in = new InputStreamReader(Objects.requireNonNull(Places.class.getResourceAsStream("/exiles-locations.json")), StandardCharsets.UTF_8)) {
            var data = JsonParser.parseReader(in).getAsJsonObject();
            var items = texts(data.getAsJsonArray("drops"));
            var all = new ArrayList<Location>();
            for (var element : data.getAsJsonArray("places")) {
                var o = element.getAsJsonObject();
                var mobs = new ArrayList<Mob>();
                for (var row : list(o, "mobs")) {
                    var mob = row.getAsJsonArray();
                    mobs.add(new Mob(mob.get(0).getAsString().intern(), mob.get(1).getAsInt(), mob.get(2).isJsonNull() ? 0 : mob.get(2).getAsInt()));
                }
                var drops = new ArrayList<Drop>();
                for (var drop : list(o, "drops")) drops.add(new Drop(items.get(drop.getAsInt() / 10), drop.getAsInt() % 10));
                all.add(new Location(text(o, "id"), text(o, "name"), text(o, "layer"), o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt(),
                        text(o, "icon"), text(o, "type"), text(o, "sub"), List.copyOf(mobs), texts(list(o, "blocks")), texts(list(o, "flights")), List.copyOf(drops)));
            }
            return List.copyOf(all);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private static JsonArray list(JsonObject o, String key) { return o.has(key) ? o.getAsJsonArray(key) : new JsonArray(); }
    private static String text(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsString() : ""; }
    private static List<String> texts(JsonArray values) { return values.asList().stream().map(v -> v.getAsString()).toList(); }

    public static Location byId(String id) { return BY_ID.get(id); }
    public static List<String> categories() { return GROUPS.values().stream().sorted().toList(); }
    /** Where a merchant stands as x, y, z. Null when the map does not list them, or lists several. */
    public static int[] merchant(String name) {
        var found = ALL.stream().filter(p -> p.layer().equals("npc") && p.name().equalsIgnoreCase(name)).toList();
        return found.size() == 1 ? new int[]{found.getFirst().x(), found.getFirst().y(), found.getFirst().z()} : null;
    }
    static String layer(String category) {
        for (var group : GROUPS.entrySet()) if (group.getValue().equals(category)) return group.getKey();
        throw new IllegalArgumentException("Unknown pin category " + category);
    }
}
