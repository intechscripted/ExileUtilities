package exiles.pins;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointVisibilityType;
import xaero.hud.minimap.waypoint.io.WaypointIO;
import xaero.hud.minimap.world.MinimapWorld;

/** Runs the pin import and destinations against the real Xaero's Minimap classes. */
public final class XaeroPinsCheck {
    private static void expect(Object actual, Object wanted) {
        if (!Objects.equals(actual, wanted)) throw new AssertionError(actual + " differs from " + wanted);
    }
    /** A world without a container, which would need a running game. */
    private static MinimapWorld world() throws ReflectiveOperationException {
        var constructor = MinimapWorld.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var world = (MinimapWorld) constructor.newInstance(null, "waypoints", null);
        world.addWaypointSet(MinimapWorld.DEFAULT_SET);
        world.setCurrentWaypointSetId(MinimapWorld.DEFAULT_SET);
        return world;
    }
    private static List<Waypoint> saved(MinimapWorld world) {
        var all = new ArrayList<Waypoint>();
        world.getIterableWaypointSets().forEach(set -> set.addTo(all));
        return all;
    }

    private static List<Waypoint> pins(MinimapWorld world, String layer) {
        var pins = new ArrayList<Waypoint>();
        world.getWaypointSet(XaeroPins.setName(layer)).addTo(pins);
        return pins;
    }

    private static void pins() throws ReflectiveOperationException {
        var world = world();
        var all = Places.categories().stream().map(Places::layer).toList();
        expect(XaeroPins.sync(world, all), true);
        expect(saved(world).size(), Places.ALL.size());
        expect(world.getSetCount(), Places.GROUPS.size() + 1);
        expect(world.getWaypointSet(MinimapWorld.DEFAULT_SET).isEmpty(), true);
        expect(world.getCurrentWaypointSetId(), MinimapWorld.DEFAULT_SET);
        expect(pins(world, "mines").size(), 26);
        for (String layer : all) expect(XaeroPins.setName(layer).contains(":"), false); // Xaero's separates saved fields with colons.
        for (var pin : pins(world, "mines")) expect(pin.getInitials(), pin.getName().substring(0, 1));
        expect(XaeroPins.sync(world, all), false); // Joining again must not duplicate pins.

        // Edits, deletions and the player's own waypoints survive joining again.
        var mines = world.getWaypointSet(XaeroPins.setName("mines"));
        mines.remove(mines.get(0));
        mines.get(0).setName("Renamed");
        var own = new Waypoint(1, 2, 3, "My chest", "M", WaypointColor.RED);
        mines.add(own);
        expect(XaeroPins.sync(world, all), false);
        expect(mines.size(), 26);
        expect(pins(world, "mines").stream().anyMatch(p -> p.getName().equals("Renamed")), true);

        // Hiding a group removes its set, but never the player's own waypoints.
        world.setCurrentWaypointSetId(XaeroPins.setName("boss"));
        var some = all.stream().filter(layer -> !layer.equals("mines") && !layer.equals("boss")).toList();
        expect(XaeroPins.sync(world, some), true);
        expect(world.getWaypointSet(XaeroPins.setName("boss")), null);
        expect(world.getCurrentWaypointSetId(), MinimapWorld.DEFAULT_SET);
        expect(pins(world, "mines"), List.of(own));
        expect(XaeroPins.sync(world, some), false);
        expect(XaeroPins.sync(world, all), true);
        expect(saved(world).size(), Places.ALL.size() + 1);

        var grotto = Places.ALL.stream().filter(p -> p.name().equals("Lakeside Grotto")).findFirst().orElseThrow();
        own.setVisibility(WaypointVisibilityType.GLOBAL);
        XaeroPins.focus(world, grotto.x(), grotto.z());
        int near = 0;
        for (var pin : saved(world)) {
            if (pin == own) continue;
            boolean close = Math.hypot(pin.getX() + 0.5 - grotto.x(), pin.getZ() + 0.5 - grotto.z()) <= 100;
            expect(pin.getVisibility(), close ? WaypointVisibilityType.LOCAL : WaypointVisibilityType.WORLD_MAP_LOCAL);
            if (close) near++;
        }
        if (near == 0 || near > 60) throw new AssertionError("Unexpected number of nearby pins: " + near);
        XaeroPins.focus(world, Double.NaN, grotto.z()); // In the lobby
        for (var pin : saved(world)) expect(pin.getVisibility(), pin == own ? WaypointVisibilityType.GLOBAL : WaypointVisibilityType.WORLD_MAP_LOCAL);

        XaeroPins.sync(world, List.of());
        expect(saved(world), List.of(own));
    }

    private static void symbols() {
        var wanted = Map.of("A \u00B7 Amethyst Cavern", "A", "Albino Rats", "AR", "Air Ruins", "AR", "The Basilisk", "B", "Ol'dur", "O",
                "Depths of Despair", "DD", "Ents & Giant Ent", "EG", "???????", "?", "Queen's Quarry", "QQ", "\uD83D\uDC8E", "\uD83D\uDC8E");
        wanted.forEach((name, symbol) -> expect(XaeroPins.symbol(name), symbol));
        for (var place : Places.ALL) {
            String symbol = XaeroPins.symbol(place);
            expect(symbol.isBlank(), false);
            if (place.layer().equals("mines")) expect("waystone:" + symbol.toLowerCase(Locale.ROOT), place.id());
        }
    }

    private static void destinations() throws Exception {
        var world = world();
        XaeroPins.sync(world, List.of("mines"));
        int bundled = saved(world).size();
        var own = new Waypoint(1, 2, 3, "My base", "B", WaypointColor.RED);
        world.getCurrentWaypointSet().add(own);
        var ownTarget = XaeroPins.destination("Mine", 7, 8, 9, WaypointColor.RED, "X");
        world.getCurrentWaypointSet().add(ownTarget);
        for (String name : List.of("First", "Tricky: name"))
            XaeroPins.replaceDestination(world, XaeroPins.MAP_TARGET, XaeroPins.destination(name, 290, 130, 937, WaypointColor.YELLOW, XaeroPins.MAP_TARGET));
        XaeroPins.replaceDestination(world, XaeroPins.CHAT_TARGET, XaeroPins.destination("Chat", 5, 6, 7, WaypointColor.BLUE, XaeroPins.CHAT_TARGET));
        var names = new ArrayList<String>();
        world.getWaypointSet(MinimapWorld.DEFAULT_SET).getWaypoints().forEach(w -> names.add(w.getName()));
        Collections.sort(names);
        expect(names, List.of("Chat", "Mine", "My base", "Tricky: name")); // Only our own older target is replaced.

        expect(XaeroPins.addPermanent(world, "\uD83D\uDC8E gems", 10, 20, 30, WaypointColor.GREEN), "");
        expect(XaeroPins.addPermanent(world, "again", 10, 20, 30, WaypointColor.GREEN), "This coordinate already has a waypoint.");
        expect(XaeroPins.addPermanent(world, "at target", 290, 130, 937, WaypointColor.GREEN), "");

        // Write and read the waypoint file the way Xaero's does across a lobby change or restart.
        var unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        var io = (WaypointIO) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(WaypointIO.class);
        var bytes = new ByteArrayOutputStream();
        try (var out = new OutputStreamWriter(bytes, StandardCharsets.UTF_8)) { io.saveWaypoints(world, out); }
        var loaded = world();
        for (String line : bytes.toString(StandardCharsets.UTF_8).split("\n")) if (!line.startsWith("#")) io.checkLine(line.split(":"), loaded);
        expect(saved(loaded).size(), saved(world).size());
        expect(pins(loaded, "mines").size(), bundled);
        expect(XaeroPins.sync(loaded, List.of("mines")), false); // A restart keeps the saved set.
        var target = saved(loaded).stream().filter(w -> XaeroPins.MAP_TARGET.equals(w.getInitials())).findFirst().orElseThrow();
        expect(target.getName(), "Tricky: name");
        expect(target.isDestination(), true);
        expect(target.getVisibility(), WaypointVisibilityType.GLOBAL);
        XaeroPins.replaceDestination(loaded, XaeroPins.MAP_TARGET, XaeroPins.destination("After restart", 1, 1, 1, WaypointColor.YELLOW, XaeroPins.MAP_TARGET));
        expect(saved(loaded).stream().filter(w -> XaeroPins.MAP_TARGET.equals(w.getInitials())).count(), 1L);
        // Our own map takes over. Only what this mod made as a destination goes.
        int all = saved(loaded).size();
        expect(XaeroPins.forgetDestination(loaded), true);
        expect(saved(loaded).size(), all - 2);
        expect(saved(loaded).stream().anyMatch(w -> w.getName().equals("Mine")) && saved(loaded).stream().anyMatch(w -> w.getName().equals("My base")), true);
        expect(XaeroPins.forgetDestination(loaded), false);
    }

    private static void guide() throws Exception {
        var world = world();
        XaeroPins.sync(world, List.of("mines"));
        expect(XaeroPins.guided(world), List.of()); // Ordinary pins have no beam.
        expect(XaeroPins.cancel(world), "There is no destination to cancel.");
        XaeroPins.replaceDestination(world, XaeroPins.MAP_TARGET, XaeroPins.destination("Older", 1, 1, 1, WaypointColor.YELLOW, XaeroPins.MAP_TARGET));
        Thread.sleep(5);
        var own = new Waypoint(5, 5, 5, "Quick", "Q", WaypointColor.RED);
        own.setTemporary(true);
        world.getWaypointSet(XaeroPins.setName("mines")).add(own);
        expect(XaeroPins.guided(world).stream().map(Waypoint::getName).toList(), List.of("Quick", "Older"));
        own.setDisabled(true);
        expect(XaeroPins.guided(world).stream().map(Waypoint::getName).toList(), List.of("Older"));
        own.setTemporary(true); // Xaero's enables it again as well.
        expect(XaeroPins.cancel(world), "");
        expect(XaeroPins.guided(world).stream().map(Waypoint::getName).toList(), List.of("Older"));
        expect(XaeroPins.cancel(world), "");
        expect(saved(world).size(), 26);

        // Minecraft yaw: 0 is south (+Z), 90 west, 180 north and -90 east.
        expect(Math.round(DestinationGuide.turn(0, 10, 0)), 0);
        expect(Math.round(DestinationGuide.turn(-10, 0, 0)), 90);
        expect(Math.round(DestinationGuide.turn(10, 0, 0)), -90);
        expect(Math.round(DestinationGuide.turn(10, 0, 630)), 0);
        expect(Math.round(DestinationGuide.turn(10, 0, 180)), 90);
        expect(DestinationGuide.pull(50, 100), 1.0);
        expect(DestinationGuide.pull(400, 100), 0.25);
    }

    private static void arrivals() throws Exception {
        var near = new Arrival();
        var pin = new Object();
        expect(near.reached(pin, 3, 0, 0), false); // Set right here, so it stays
        expect(near.reached(pin, 9, 0, 0), false);
        expect(near.reached(pin, 0, 40, 0), false); // Far below
        expect(near.reached(pin, 5, -6, 6), true); // Xaero's own rule misses this height
        expect(near.reached(pin, 5, 0, 5), false);
        near.reached(pin, 50, 0, 0);
        near.keep(List.of());
        expect(near.reached(pin, 0, 0, 0), false);

        var world = world();
        var arrival = new Arrival();
        XaeroPins.replaceDestination(world, XaeroPins.MAP_TARGET, XaeroPins.destination("Map", 100, 70, 0, WaypointColor.YELLOW, XaeroPins.MAP_TARGET));
        XaeroPins.replaceDestination(world, XaeroPins.CHAT_TARGET, XaeroPins.destination("Chat", 200, 70, 0, WaypointColor.BLUE, XaeroPins.CHAT_TARGET));
        var own = new Waypoint(300, 70, 0, "Own", "O", WaypointColor.RED);
        own.setTemporary(true);
        world.getCurrentWaypointSet().add(own);
        for (double x = 0; x <= 400; x += 3) XaeroPins.arrive(world, XaeroPins.guided(world), arrival, x, 76, 5);
        expect(XaeroPins.guided(world), List.of()); // None of them comes back
        expect(saved(world), List.of(own)); // The player's own is kept

        var book = com.charted.waypoint.WaypointBook.class.getDeclaredConstructor(List.class, boolean.class);
        book.setAccessible(true);
        var charted = (com.charted.waypoint.WaypointBook) book.newInstance(new ArrayList<>(), false);
        MapPins.destination(charted, "Map", 100, 70, 0);
        String dim = "minecraft:overworld";
        expect(MapPins.arrive(charted, arrival, dim, 0, 0).size(), 0);
        expect(MapPins.arrive(charted, arrival, "minecraft:the_nether", 100, 0).size(), 0);
        expect(MapPins.arrive(charted, arrival, dim, 0, 0).size(), 0);
        expect(MapPins.arrive(charted, arrival, dim, 95, 4).size(), 1);
    }

    /** A 134-pixel minimap with one line of coordinates, on a 958 by 520 screen. */
    private static void timers() {
        var topLeft = new TimerSpot.Box(0, 0, 134, 134).withLines(1, 520);
        expect(topLeft, new TimerSpot.Box(0, 0, 134, 144));
        expect(TimerSpot.clear(38, 30, 4, 180, topLeft, 520), 150);
        expect(TimerSpot.clear(38, 0, 4, 180, topLeft, 520), 38);
        expect(TimerSpot.clear(8, 30, 770, 954, topLeft, 520), 8);
        expect(TimerSpot.clear(484, 30, 4, 180, topLeft, 520), 484);
        var bottomRight = new TimerSpot.Box(824, 386, 958, 520).withLines(2, 520);
        expect(bottomRight, new TimerSpot.Box(824, 366, 958, 520));
        expect(TimerSpot.clear(484, 30, 770, 954, bottomRight, 520), 336);
        // No room on either side of a minimap that fills the screen.
        expect(TimerSpot.clear(38, 30, 4, 180, new TimerSpot.Box(0, 0, 500, 500), 520), 38);
        TimerSpot.addLines(1);
        TimerSpot.addLines(2);
        expect(TimerSpot.takeLines(), 3);
        expect(TimerSpot.takeLines(), 0);
    }

    private static void rejects(String payload) {
        try { MapSupport.Destination.parse(payload); }
        catch (IllegalArgumentException e) { return; }
        throw new AssertionError("Accepted " + payload);
    }

    public static void main(String[] args) throws Exception {
        pins();
        symbols();
        destinations();
        guide();
        arrivals();
        timers();
        for (var color : WaypointColor.values()) expect(XaeroPins.nearest(color.getHex()).getHex(), color.getHex());
        for (String layer : Places.GROUPS.keySet()) XaeroSupport.feature(layer);
        for (String category : Places.categories()) expect(Places.GROUPS.get(Places.layer(category)), category);
        expect(MapSupport.Destination.parse("1\t-2\t3\tName"), new MapSupport.Destination("Name", 1, -2, 3));
        for (String bad : List.of("", "1\t2\t3", "1\t2\t3\t ", "1\t2\t30000001\tFar", "1\t2\t3\tTwo\nlines", "x\t2\t3\tName")) rejects(bad);
        System.out.println("Xaero pins check passed.");
    }
}
