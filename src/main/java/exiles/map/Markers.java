package exiles.map;

import exiles.items.CraftPins;
import exiles.items.ItemBook;
import exiles.paths.MapLine;
import exiles.pins.Places;
import exiles.timers.Schedule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/** Everything that has an icon on the map and the minimap, and the drawing that both share. */
final class Markers {
    /** The colour is opaque ARGB. The place or the point is null, and the mine is only set for the Elder Mines. */
    record Marker(String name, String type, String layer, int color, int icon, int tint, int x, int y, int z, Places.Location place, MapBook.Point point, Schedule mine) {
        /** Smaller, because there are many. */
        boolean minor() { return point == null && switch (layer) { case "hostile", "safe", "crafting", "campfire", "npc" -> true; default -> false; }; }
    }
    /** The order in which tools/map_icons.py draws them. */
    private static final List<String> NAMES = List.of(("a b c d e f g h i j k l m n o p q r s t u v w x y z hostile safe boss special elder crafting campfire "
            + "npc npc-buy npc-sell npc-special flight portal spawn pin flag death player "
            + "house star heart crown sword pickaxe shield chest coin gem key potion book fish tree warning").split(" "));
    /** One that the player can choose for a waypoint. Those that are only a shape take its colour. */
    record Choice(String id, String label, int icon, boolean shape) {}
    static final List<Choice> CHOICES = choices();
    private static List<Choice> choices() {
        var all = new ArrayList<Choice>();
        for (String id : "pin flag star heart house crown sword pickaxe shield chest coin gem key potion book fish tree warning death".split(" ")) all.add(choice(id, id, true));
        for (String id : "hostile:Hostile camp,safe:Safe camp,boss:Boss,special:Special mine,elder:Elder mine,crafting:Crafting table,campfire:Campfire,npc:Person,npc-buy:Merchant,npc-sell:Shop,npc-special:Special person,flight:Flight point,portal:Portal,spawn:Spawn".split(","))
            all.add(choice(id.substring(0, id.indexOf(':')), id.substring(id.indexOf(':') + 1), false));
        for (char c = 'a'; c <= 'z'; c++) all.add(choice("" + c, "" + c, false));
        return List.copyOf(all);
    }
    private static Choice choice(String id, String label, boolean shape) { return new Choice(id, id.equals("death") ? "Skull" : label.substring(0, 1).toUpperCase(Locale.ROOT) + label.substring(1), NAMES.indexOf(id), shape); }
    static Choice choice(String id) { return CHOICES.stream().filter(c -> c.id.equals(id)).findFirst().orElse(CHOICES.getFirst()); }
    static final Identifier ICONS = Identifier.fromNamespaceAndPath("exiles_utilities", "textures/gui/map_icons.png");
    static final int PIN = NAMES.indexOf("pin"), FLAG = NAMES.indexOf("flag"), DEATH = NAMES.indexOf("death"), PLAYER = NAMES.indexOf("player");
    /** What is drawn later covers the rest. */
    private static final List<String> ORDER = List.of("safe", "hostile", "campfire", "crafting", "npc", "spawn", "portal", "flight", "boss", "special", "mines");
    static final List<Marker> PLACES = Places.ALL.stream().map(Markers::of).sorted(Comparator.comparingInt(m -> ORDER.indexOf(m.layer))).toList();
    private static List<Marker> shown = List.of();
    private static int shownVersion = -1;

    private Markers() {}

    private static Marker of(Places.Location p) {
        var mine = Schedule.MINES.stream().filter(m -> p.layer().equals("special") && m.name().equals(p.name())).findFirst().orElse(null);
        return new Marker(p.name(), p.sub().isEmpty() || p.layer().equals("hostile") || p.layer().equals("safe") || p.layer().equals("portal") ? p.type() : p.type() + " · " + p.sub(),
                p.layer(), 0xFF000000 | Places.COLORS.get(p.layer()), icon(p, mine != null), -1, p.x(), p.y(), p.z(), p, null, mine);
    }
    private static int icon(Places.Location p, boolean elder) {
        String name = switch (p.layer()) {
            case "mines" -> p.name().substring(0, 1).toLowerCase(Locale.ROOT);
            case "special" -> elder ? "elder" : "special";
            case "npc" -> p.icon();
            default -> p.layer();
        };
        int at = NAMES.indexOf(name);
        return at < 0 ? NAMES.indexOf("npc") : at;
    }
    static int layerIcon(String layer) { return NAMES.indexOf(layer.equals("mines") ? "a" : layer.equals(MapBook.OWN) ? "pin" : layer); }

    static Marker of(MapBook.Point p) {
        var choice = choice(p.icon());
        return new Marker(p.name(), p.death() ? "You died here" : "Your waypoint", MapBook.OWN, 0xFF000000 | p.color(), p.death() ? DEATH : choice.icon, p.death() || !choice.shape ? -1 : 0xFF000000 | p.color(),
                p.x(), p.y(), p.z(), null, p, null);
    }

    /** The groups that are switched on, and the player's own waypoints. */
    static List<Marker> shown() {
        if (shownVersion == MapBook.version) return shown;
        shownVersion = MapBook.version;
        var next = new ArrayList<Marker>();
        for (var marker : PLACES) if (MapBook.shown(marker.layer)) next.add(marker);
        if (MapBook.shown(MapBook.OWN)) for (var point : MapBook.data.points) next.add(of(point));
        return shown = List.copyOf(next);
    }
    static List<Marker> matching(Predicate<Places.Location> test) { return PLACES.stream().filter(m -> test.test(m.place)).toList(); }
    static List<Marker> dropping(String item) { return matching(p -> p.drops().stream().anyMatch(d -> d.item().equalsIgnoreCase(item))); }
    static List<Marker> withMob(String mob) { return matching(p -> p.mobs().stream().anyMatch(m -> m.name().equalsIgnoreCase(mob))); }
    /** Where the player can get what the pinned crafts still need. */
    static List<Marker> forCrafts() {
        var names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        var merchants = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String id : CraftPins.missing()) {
            names.add(ItemBook.name(id));
            merchants.addAll(ItemBook.sellers(id));
        }
        if (names.isEmpty()) return List.of();
        return matching(p -> p.drops().stream().anyMatch(d -> names.contains(d.item())) || p.layer().equals("npc") && merchants.contains(p.name()));
    }

    /** An icon with its middle at this place. All sizes are in pixels of the screen. */
    static void icon(GuiGraphicsExtractor g, int icon, int tint, int x, int y, int size) {
        g.blit(GuiPipeline.TEXTURED, ICONS, x - size / 2, y - size / 2, icon % 16 * 16, icon / 16 * 16, size, size, 16, 16, 256, 64, tint);
    }
    /** The same, turned clockwise by this angle. */
    static void turned(GuiGraphicsExtractor g, int icon, int tint, double x, double y, int size, double angle) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().rotate((float) angle);
        icon(g, icon, tint, 0, 0, size);
        g.pose().popMatrix();
    }
    /** The player: an arrow, or the head of the skin with a small pointer that shows where it looks. */
    static void you(GuiGraphicsExtractor g, net.minecraft.client.player.AbstractClientPlayer player, double x, double y, int arrow, int head, double angle) {
        if (!MapBook.data.head) { turned(g, PLAYER, 0xFFFFFFFF, x, y, arrow, angle); return; }
        int cx = (int) Math.round(x), cy = (int) Math.round(y), half = head / 2, unit = head / 8, far = (int) Math.ceil(half * 1.42) + 2 * unit;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate((float) angle);
        for (int row = 0; row <= 3; row++) g.fill(-(row + 1) * unit, -far - (3 - row) * unit, (row + 1) * unit, -far - (2 - row) * unit, 0xFF0D1418);
        for (int row = 1; row <= 2; row++) g.fill(-row * unit, -far - (3 - row) * unit, row * unit, -far - (2 - row) * unit, 0xFFFFFFFF);
        g.pose().popMatrix();
        g.fill(cx - half - unit, cy - half - unit, cx + half + unit, cy + half + unit, 0xFF0D1418);
        net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, player.getSkin(), cx - half, cy - half, head);
    }
    /** One unit is one pixel of the screen while this draws. */
    static void pixels(GuiGraphicsExtractor g, double guiScale, Runnable contents) {
        g.pose().pushMatrix();
        g.pose().scale((float) (1 / guiScale), (float) (1 / guiScale));
        contents.run();
        g.pose().popMatrix();
    }
    static MapLine.Brush brush(GuiGraphicsExtractor g) {
        var pose = g.pose();
        return (x1, y1, x2, y2, wide, color) -> {
            pose.pushMatrix();
            pose.translate((float) x1, (float) y1);
            pose.rotate((float) Math.atan2(y2 - y1, x2 - x1));
            // Half a width longer at both ends, so that corners close.
            pose.translate((float) (-wide / 2), (float) (-wide / 2));
            pose.scale((float) (Math.hypot(x2 - x1, y2 - y1) + wide), (float) wide);
            g.fill(0, 0, 1, 1, color);
            pose.popMatrix();
        };
    }
    /** The way a player looks, clockwise from the top of this view. */
    static double facing(View view, float yaw) {
        double turn = Math.toRadians(yaw), dx = -Math.sin(turn), dz = Math.cos(turn);
        double across = dx * Math.cos(view.yaw()) - dz * Math.sin(view.yaw()), down = (dx * Math.sin(view.yaw()) + dz * Math.cos(view.yaw())) * Math.sin(view.tilt());
        return Math.atan2(across, -down);
    }
    static String distance(double blocks) { return blocks >= 1000 ? String.format(Locale.ROOT, "%.1f km", blocks / 1000) : Math.round(blocks) + " m"; }
    static final Set<String> TALL = Set.of("mines", "special", "boss", "flight");
}
