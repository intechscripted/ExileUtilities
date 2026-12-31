package exiles.pins;

import exiles.pages.MineBoundsWorld;
import exiles.timers.Settings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.WaypointVisibilityType;
import xaero.hud.minimap.waypoint.set.WaypointSet;
import xaero.hud.minimap.world.MinimapWorld;

/**
 * Adds the Exiles locations to Xaero's Minimap, with one waypoint set for each category.
 * The sets are saved with the player's own, so edited and deleted pins stay that way.
 * Only reach this class through {@link XaeroSupport}.
 */
final class XaeroPins {
    private record Spot(int x, int y, int z) {}
    private static final Map<String, WaypointColor> COLORS = Map.ofEntries(Map.entry("mines", WaypointColor.GREEN), Map.entry("special", WaypointColor.PURPLE),
            Map.entry("hostile", WaypointColor.RED), Map.entry("safe", WaypointColor.AQUA), Map.entry("boss", WaypointColor.MAGENTA), Map.entry("npc", WaypointColor.GOLD),
            Map.entry("flight", WaypointColor.LIGHT_BLUE), Map.entry("portal", WaypointColor.DARK_PURPLE), Map.entry("spawn", WaypointColor.YELLOW),
            Map.entry("crafting", WaypointColor.DARK_RED), Map.entry("campfire", WaypointColor.GRAY));
    /** Tells our pins apart from any waypoints that the player adds to the same set. */
    private static final Map<String, Set<Spot>> SPOTS = Places.ALL.stream().collect(Collectors.groupingBy(
            Places.Location::layer, Collectors.mapping(p -> new Spot(p.x(), p.y(), p.z()), Collectors.toSet())));
    private static final Set<String> MINOR_WORDS = Set.of("the", "of", "and", "a", "an");
    /** Matches the range of the pins imported into Charted. */
    private static final int RANGE = 100;
    /** These symbols identify our own destinations when a new one replaces them. */
    static final String MAP_TARGET = "EU", CHAT_TARGET = "EC";
    private static MinimapWorld synced;
    private static List<String> applied = List.of();
    private static int ticks;
    private static final Arrival ARRIVAL = new Arrival();
    /** The player's own waypoints that the arrow has led to. They stay in Xaero's, but the arrow and beam leave them alone. */
    private static final Set<Waypoint> done = Collections.newSetFromMap(new IdentityHashMap<>());
    private static MinimapWorld guiding;
    private static List<Waypoint> leading = List.of();

    private XaeroPins() {}

    static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || !MineBoundsWorld.onServer()) {
            synced = guiding = null;
            leading = List.of();
            DestinationGuide.show(List.of());
            return;
        }
        // Look every tick, because a fast player crosses the area within a second.
        if (++ticks % 10 != 0) {
            if (guiding != null && MineBoundsWorld.onServer() && mc.level.dimension() == Level.OVERWORLD && !MineBoundsWorld.lobby(mc.level)) arrive(mc);
            return;
        }
        MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        var world = session == null ? null : overworld(mc, session);
        boolean lobby = MineBoundsWorld.lobby(mc.level);
        guiding = lobby ? null : world;
        guide(mc);
        if (world == null) return;
        var wanted = wanted();
        // Our own map keeps the destination. One that was left here would stay on the screen for good.
        boolean left = !lobby && MapSupport.own() && forgetDestination(world);
        if (!lobby && (left || world != synced || !wanted.equals(applied))) {
            if (sync(world, wanted) | left) {
                try { session.getWorldManagerIO().saveWorld(world); }
                catch (IOException e) {
                    System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not save the Xaero's waypoint sets", e);
                }
                XaeroSupport.refresh();
            }
            synced = world;
            applied = wanted;
        }
        // The lobby has its own coordinates, so no pin counts as nearby there.
        focus(world, lobby ? Double.NaN : mc.player.getX(), mc.player.getZ());
    }

    private static void guide(Minecraft mc) {
        leading = guiding == null || MapSupport.own() ? List.of() : guided(guiding);
        ARRIVAL.keep(leading);
        DestinationGuide.show(leading.stream().map(w -> new DestinationGuide.Target(w.getLocalizedName(), w.getX(), height(w, mc.player.getBlockY()), w.getZ(),
                0xFF000000 | w.getWaypointColor().getHex())).toList());
    }
    private static int height(Waypoint pin, int unknown) { return pin.isYIncluded() ? pin.getY() : unknown; }

    private static void arrive(Minecraft mc) {
        var reached = arrive(guiding, leading, ARRIVAL, mc.player.getX(), mc.player.getY(), mc.player.getZ());
        if (reached.isEmpty()) return;
        for (var pin : reached) DestinationGuide.arrived(pin.getLocalizedName());
        if (reached.stream().anyMatch(XaeroPins::replaceable)) save(world -> "");
        guide(mc);
    }

    /** Removes our own destinations that the player has just come to, and stops leading to the player's. Returns both. */
    static List<Waypoint> arrive(MinimapWorld world, List<Waypoint> pins, Arrival arrival, double x, double y, double z) {
        var reached = pins.stream().filter(w -> arrival.reached(w, w.getX() + 0.5 - x, height(w, (int) y) - y, w.getZ() + 0.5 - z)).toList();
        for (var pin : reached) {
            if (replaceable(pin)) for (var set : world.getIterableWaypointSets()) set.removeAll(List.of(pin));
            else done.add(pin);
        }
        return reached;
    }
    private static boolean replaceable(Waypoint pin) {
        return pin.isDestination() && (MAP_TARGET.equals(pin.getInitials()) || CHAT_TARGET.equals(pin.getInitials()));
    }

    /** Null outside the overworld, and for the moment that Xaero's takes to follow a dimension change. */
    private static MinimapWorld overworld(Minecraft mc, MinimapSession session) {
        if (mc.level.dimension() != Level.OVERWORLD) return null;
        var root = session.getWorldManager().getAutoRootContainer();
        var world = session.getWorldManager().getAutoWorld();
        if (root == null || world == null) return null;
        var path = root.getPath().resolve(session.getDimensionHelper().getDimensionDirectoryName(Level.OVERWORLD));
        return path.equals(world.getContainer().getPath()) ? world : null;
    }

    /** Destinations and temporary waypoints, newest first, including those that the player made in Xaero's. */
    static List<Waypoint> guided(MinimapWorld world) {
        var found = new ArrayList<Waypoint>();
        for (var set : world.getIterableWaypointSets())
            for (var pin : set.getWaypoints())
                if ((pin.isDestination() || pin.isTemporary()) && !pin.isDisabled() && !done.contains(pin)) found.add(pin);
        found.sort(Comparator.comparingLong(Waypoint::getCreatedAt).reversed());
        return found;
    }

    static String cancel() {
        if (!MineBoundsWorld.onServer()) return "Join Exiles first.";
        return save(XaeroPins::cancel);
    }

    /** Removes the waypoint that the arrow follows. */
    static String cancel(MinimapWorld world) {
        var found = guided(world);
        if (found.isEmpty()) return "There is no destination to cancel.";
        for (var set : world.getIterableWaypointSets()) set.removeAll(List.of(found.getFirst()));
        return "";
    }

    static String forgetDestination() {
        return save(world -> {
            forgetDestination(world);
            return "";
        });
    }
    /** Returns whether there was one. */
    static boolean forgetDestination(MinimapWorld world) {
        boolean any = false;
        for (var set : world.getIterableWaypointSets()) {
            var made = new ArrayList<Waypoint>();
            for (var pin : set.getWaypoints()) if (replaceable(pin)) made.add(pin);
            set.removeAll(made);
            any |= !made.isEmpty();
        }
        return any;
    }

    static List<String> wanted() {
        if (!Settings.active.enabled(Settings.Feature.PIN_IMPORT) || MapSupport.own()) return List.of();
        return Places.categories().stream().map(Places::layer)
                .filter(layer -> Settings.active.enabled(XaeroSupport.feature(layer))).toList();
    }

    static String setName(String layer) { return "Exiles " + Places.GROUPS.get(layer); }

    private static boolean ours(String layer, Waypoint pin) {
        return !pin.isDestination() && SPOTS.get(layer).contains(new Spot(pin.getX(), pin.getY(), pin.getZ()));
    }

    private static List<Waypoint> ours(String layer, WaypointSet set) {
        var pins = new ArrayList<Waypoint>();
        for (var pin : set.getWaypoints()) if (ours(layer, pin)) pins.add(pin);
        return pins;
    }

    /** Adds the wanted sets that have no pins yet and takes our pins out of the others. Returns whether anything changed. */
    static boolean sync(MinimapWorld world, List<String> wanted) {
        boolean changed = false;
        for (String category : Places.categories()) {
            String layer = Places.layer(category), name = setName(layer);
            var set = world.getWaypointSet(name);
            var pins = set == null ? List.<Waypoint>of() : ours(layer, set);
            if (wanted.contains(layer)) {
                if (!pins.isEmpty()) continue;
                if (set == null) {
                    world.addWaypointSet(name);
                    set = world.getWaypointSet(name);
                }
                for (var place : Places.ALL) if (place.layer().equals(layer)) set.add(pin(place));
                changed = true;
            } else if (set != null) {
                set.removeAll(pins);
                changed |= !pins.isEmpty();
                // Keep a set that still holds the player's own waypoints.
                if (!set.isEmpty()) continue;
                if (name.equals(world.getCurrentWaypointSetId())) {
                    if (world.getWaypointSet(MinimapWorld.DEFAULT_SET) == null) world.addWaypointSet(MinimapWorld.DEFAULT_SET);
                    world.setCurrentWaypointSetId(MinimapWorld.DEFAULT_SET);
                }
                world.removeWaypointSet(name);
                changed = true;
            }
        }
        return changed;
    }

    private static Waypoint pin(Places.Location place) {
        var pin = new Waypoint(place.x(), place.y(), place.z(), place.name(), symbol(place), COLORS.get(place.layer()), WaypointPurpose.NORMAL);
        pin.setVisibility(WaypointVisibilityType.WORLD_MAP_LOCAL);
        return pin;
    }

    /** Mines A to Z are known by their letter. */
    static String symbol(Places.Location place) {
        return switch (place.layer()) {
            case "mines" -> place.name().substring(0, 1);
            case "crafting" -> "CT";
            case "campfire" -> "CF";
            default -> symbol(place.name());
        };
    }

    /** The mine letter from a flight point such as "A · Amethyst Cavern", otherwise the initials of up to two words. */
    static String symbol(String name) {
        if (name.length() > 2 && name.startsWith(" \u00B7", 1)) return name.substring(0, 1);
        var initials = new StringBuilder();
        for (String word : name.split("[^\\p{L}\\p{N}'\u2019]+")) {
            if (word.isEmpty() || MINOR_WORDS.contains(word.toLowerCase(Locale.ROOT))) continue;
            initials.appendCodePoint(Character.toUpperCase(word.codePointAt(0)));
            if (initials.codePointCount(0, initials.length()) == 2) break;
        }
        if (!initials.isEmpty()) return initials.toString();
        String text = name.strip();
        return text.substring(0, text.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
    }

    /** Distant pins stay on the full world map. Otherwise hundreds would line the edge of the minimap. */
    static void focus(MinimapWorld world, double x, double z) {
        for (String layer : Places.GROUPS.keySet()) {
            var set = world.getWaypointSet(setName(layer));
            if (set == null) continue;
            for (var pin : set.getWaypoints()) {
                if (!ours(layer, pin)) continue;
                double dx = pin.getX() + 0.5 - x, dz = pin.getZ() + 0.5 - z;
                pin.setVisibility(dx * dx + dz * dz <= RANGE * RANGE ? WaypointVisibilityType.LOCAL : WaypointVisibilityType.WORLD_MAP_LOCAL);
            }
        }
    }

    static String select(MapSupport.Destination target) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !MineBoundsWorld.onServer()) return "Join Exiles to set a destination.";
        if (mc.level.dimension() != Level.OVERWORLD || MineBoundsWorld.lobby(mc.level)) return "Enter the main Exiles world, then set the destination.";
        return save(world -> replaceDestination(world, MAP_TARGET,
                destination(target.name(), target.x(), target.y(), target.z(), WaypointColor.YELLOW, MAP_TARGET)));
    }

    static String chat(String name, int x, int y, int z, int color, boolean permanent) {
        if (!MineBoundsWorld.onServer()) return "Join Exiles to save a waypoint.";
        return save(world -> {
            if (!permanent) return replaceDestination(world, CHAT_TARGET, destination(name, x, y, z, nearest(color), CHAT_TARGET));
            return addPermanent(world, name, x, y, z, nearest(color));
        });
    }

    @FunctionalInterface private interface Change { String apply(MinimapWorld world); }

    /** Returns an empty string on success. */
    private static String save(Change change) {
        MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        var world = session == null ? null : session.getWorldManager().getAutoWorld();
        if (world == null || world.getCurrentWaypointSet() == null) return "Wait for Xaero's Minimap to load.";
        String error = change.apply(world);
        if (!error.isEmpty()) return error;
        try { session.getWorldManagerIO().saveWorld(world); }
        catch (IOException e) { return "Xaero's Minimap could not save the waypoint."; }
        XaeroSupport.refresh();
        return "";
    }

    /** Kept across lobby changes. Xaero's own rule for removing it needs the exact height, so {@link Arrival} does it. */
    static Waypoint destination(String name, int x, int y, int z, WaypointColor color, String marker) {
        var target = new Waypoint(x, y, z, name, marker, color, WaypointPurpose.DESTINATION);
        target.setVisibility(WaypointVisibilityType.GLOBAL);
        return target;
    }

    static String replaceDestination(MinimapWorld world, String marker, Waypoint next) {
        for (var set : world.getIterableWaypointSets()) {
            List<Waypoint> previous = new ArrayList<>();
            for (var old : set.getWaypoints()) if (old.isDestination() && marker.equals(old.getInitials())) previous.add(old);
            set.removeAll(previous);
        }
        world.getCurrentWaypointSet().add(next, true);
        return "";
    }

    static String addPermanent(MinimapWorld world, String name, int x, int y, int z, WaypointColor color) {
        for (var set : world.getIterableWaypointSets())
            for (var old : set.getWaypoints())
                if (!old.isDestination() && old.getX() == x && old.getY() == y && old.getZ() == z)
                    return "This coordinate already has a waypoint.";
        world.getCurrentWaypointSet().add(new Waypoint(x, y, z, name, symbol(name), color, WaypointPurpose.NORMAL));
        return "";
    }

    /** Xaero's waypoints use a fixed palette. */
    static WaypointColor nearest(int rgb) {
        WaypointColor best = WaypointColor.WHITE;
        int distance = Integer.MAX_VALUE;
        for (var color : WaypointColor.values()) {
            int hex = color.getHex(), r = (hex >> 16 & 255) - (rgb >> 16 & 255), g = (hex >> 8 & 255) - (rgb >> 8 & 255), b = (hex & 255) - (rgb & 255);
            int d = r * r + g * g + b * b;
            if (d < distance) { distance = d; best = color; }
        }
        return best;
    }
}
