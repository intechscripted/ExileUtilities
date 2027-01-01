package exiles.map;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.items.ItemBook;
import exiles.map.Markers.Marker;
import exiles.pages.ItemWiki;
import exiles.pages.MineBoundsWorld;
import exiles.paths.MapLine;
import exiles.pins.DestinationGuide;
import exiles.pins.MapSupport;
import exiles.pins.Places;
import exiles.timers.UtilitySettingsScreen;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** The whole world: search at the top left, details below it, layers at the right. */
public final class MapScreen extends Screen {
    /** Something that reacts to the mouse, in interface pixels. */
    private record Hit(int x, int y, int w, int h, List<Component> tip, Runnable click, Runnable alt) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    /** One line of the search results. It opens a place, or shows all places of its kind. */
    private record Row(Marker place, String item, String title, String about, List<Marker> places) {}
    /** Places that belong together, such as all that drop one item. */
    private record Finding(String title, List<Marker> places) {}
    /** A waypoint that is being written. The old one is null for a new one. */
    private static final class Form {
        final MapBook.Point old;
        final int x, y, z;
        int color;
        String icon;
        Form(MapBook.Point old, int x, int y, int z, int color) { this.old = old; this.x = x; this.y = y; this.z = z; this.color = color; this.icon = Markers.choice(old == null ? null : old.icon()).id(); }
    }

    private static final int[] SWATCHES = {0xE86450, 0xF7B955, 0xFFE58A, 0x6CC46A, 0x66CABB, 0x58B4E8, 0x7F8CFF, 0xB57BE0, 0xF08CC0, 0xE9F1F4};
    private static final int TEXT = 0xFFE8F0F0, DIM = 0xFF9DB0B5, TITLE = 0xFF86DACE, EDGE = 0xFF66CABB, BACK = 0xF2131B21, BOX = 0xFF1E2A31, LINE = 0xFF34454D, GOLD = 0xFFFFDA87, OPEN = 0xFF90F1AF, FOG = 0xFF16222A;
    private static final int LEFT = 6, COLUMN = 186, BELOW = 30, LAYERS = 170, LAYER_ROW = 14, MARGIN = 260;
    private static final String CRAFTS = "For my crafts";

    /** Where the map was when it was last closed. A scale of 0 means that it was not open yet. */
    private static double x, z, scale, yaw, tilt = View.FLAT, base = 100;
    private double goalX, goalZ, goalScale, goalYaw, goalTilt, zoomX = -1, zoomY;
    /** The place to start at, or null to start at the player. */
    private double[] start;
    /** The map from above, and the one in 3D. */
    private final Canvas canvas = new Canvas();
    private final Mosaic mosaic = new Mosaic();
    /** The number of the area that stands out from the rest, whether it still does, and how much of that can be seen, from 0 to 1. The one before it fades out while the change goes from 0 to 1. */
    private int area, before;
    private boolean lit;
    private double glow, change = 1;
    /** Whether the other areas are darker, and by how much right now. */
    private boolean dims;
    private double dark;
    /** The area under the mouse, and since when. */
    private int pointed;
    private long pointedSince;
    /** Where the mouse was when the map opened, and whether it has moved since. */
    private double[] from;
    private boolean moved;
    private final List<Hit> hits = new ArrayList<>();
    private EditBox search, name;
    /** X, Y and Z of the waypoint that is being written. */
    private final EditBox[] spot = new EditBox[3];
    private static final String[] AXES = {"X", "Y", "Z"};
    private String query = "", message = "";
    private long messageUntil, lastFrame, turned;
    private List<Row> rows = List.of();
    private Set<Marker> matches = Set.of();
    private Finding finding;
    /** Whether the left panel lists the waypoints, and what was deleted from it last. */
    private boolean listing;
    private MapBook.Point deleted;
    private int deletedAt;
    private Marker selected, hovered;
    private Form form;
    /** The right-click menu as left, top, x, y, z, or null. */
    private int[] menu;
    /** A panel whose contents can be scrolled. The left edge is where it was last, or -1 while it is not open. */
    private static final class Pane { int left = -1, scroll, content, top, bottom; }
    /** The list or the search results, and the details of a place. They are side by side while both are open. */
    private final Pane list = new Pane(), info = new Pane();
    private double mouseX, mouseY;
    private int pressed = -1;
    /** What was under the mouse when its button went down. A click lasts longer than one frame. */
    private Marker grabbed;
    private double dragged;

    MapScreen() { super(Component.literal("Exiles map")); }

    // ---- Ways to open it ----

    private static void show(MapScreen screen) {
        var mc = Minecraft.getInstance();
        // Chat and other menus close after the click that led here.
        mc.schedule(() -> {
            if (mc.player == null) return;
            if (!MineBoundsWorld.onServer()) { mc.player.sendSystemMessage(Component.literal("Join Exiles to open its map.")); return; }
            if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
            mc.gui.setScreen(screen);
        });
    }
    public static void open() { show(new MapScreen()); }
    /** Opens with this place in the middle. */
    public static void open(int x, int z) {
        var screen = new MapScreen();
        screen.selected = Markers.PLACES.stream().filter(m -> m.x() == x && m.z() == z).findFirst().orElse(null);
        screen.start = new double[]{x + 0.5, z + 0.5};
        show(screen);
    }
    /** How many places drop this item. */
    public static int dropping(String item) { return Markers.dropping(item).size(); }
    public static void showDropping(String item) {
        var screen = new MapScreen();
        screen.finding = new Finding(item, Markers.dropping(item));
        show(screen);
    }
    /** Where to find what the pinned crafts still need. */
    public static void showCrafts() {
        var screen = new MapScreen();
        screen.finding = new Finding(CRAFTS, Markers.forCrafts());
        show(screen);
    }
    /** The waypoints as a list. */
    public static void showWaypoints() {
        var screen = new MapScreen();
        screen.listing = true;
        show(screen);
    }
    static void addHere(int x, int y, int z) {
        var screen = new MapScreen();
        screen.form = new Form(null, x, y, z, SWATCHES[4]);
        screen.start = new double[]{x + 0.5, z + 0.5};
        show(screen);
    }

    // ---- The screen ----

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!MineBoundsWorld.onServer()) onClose(); }
    @Override public void removed() {
        canvas.close();
        mosaic.close();
        Surveyor.rest();
        x = goalX; z = goalZ; scale = goalScale; yaw = goalYaw; tilt = goalTilt;
        super.removed();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    /** The search only takes the keys after a click on it, also when the game was last used with the keyboard. */
    @Override protected void setInitialFocus() { if (form != null) setFocused(name); }
    @Override protected void init() {
        boolean first = search == null;
        Surveyor.busy();
        search = addRenderableWidget(new EditBox(font, LEFT, 6, COLUMN, 18, Component.literal("Search the map")));
        search.setMaxLength(48);
        search.setHint(Component.literal("Search places, mobs, items"));
        search.setValue(query);
        search.setResponder(this::searched);
        name = addRenderableWidget(new EditBox(font, LEFT + 8, BELOW + 22, COLUMN - 16, 18, name, Component.literal("Waypoint name")));
        name.setMaxLength(40);
        name.setHint(Component.literal("Name"));
        name.setVisible(form != null);
        for (int i = 0; i < 3; i++) {
            spot[i] = addRenderableWidget(new EditBox(font, LEFT + 17 + i * 58, BELOW + 45, 45, 16, spot[i], Component.literal(AXES[i] + " coordinate")));
            // Long enough to paste all three.
            spot[i].setMaxLength(40);
            spot[i].setVisible(form != null);
            spot[i].setResponder(this::pasted);
        }
        if (first && form != null) fill();
        if (form != null) setFocused(name);
        if (!first) return;
        var mc = minecraft;
        if (scale == 0) {
            scale = 2 * gui() / 3;
            tilt = MapBook.data.worldTilted ? View.TILTED : View.FLAT;
            yaw = MapBook.data.worldTilted ? View.ASIDE : 0;
            x = 40;
            z = 255;
        }
        if (start != null) {
            x = start[0];
            z = start[1];
            base = selected != null ? selected.y() : height((int) x, (int) z);
            scale = Math.max(scale, gui());
        } else if (Surveyor.here(mc)) { var feet = Surveyor.standing(mc, 1); x = feet.x; z = feet.z; base = feet.y; }
        else base = height((int) x, (int) z);
        goalX = x; goalZ = z; goalScale = scale = step(scale); goalYaw = yaw; goalTilt = tilt;
        if (finding != null) fit(finding.places);
    }

    private double gui() { return minecraft.getWindow().getGuiScale(); }
    private int wide() { return minecraft.getWindow().getWidth(); }
    private int tall() { return minecraft.getWindow().getHeight(); }
    private double smallest() { return Math.min(wide() / 3500.0, tall() / 3100.0); }
    /** The nearest of the usual zoom steps. What was drawn for one of them fits again when the player comes back to it. */
    private double step(double at) { return Math.clamp(Math.pow(1.3, Math.rint(Math.log(at) / Math.log(1.3) * 4) / 4), smallest(), 24); }
    /** How much of the leaves is drawn. The opacity follows the actual camera zoom, with no jumps. */
    static float leafOpacity(boolean clearLeaves, double at, int height) {
        if (!clearLeaves) return 1;
        double part = Math.clamp((at * 1080 / Math.max(1, height) - 2.8) / 2.7, 0, 1);
        return (float) (1 - 0.84 * part * part * (3 - 2 * part));
    }
    private static int height(int x, int z) {
        int height = Surveyor.land().height(x, z);
        return height == Terrain.NONE ? 90 : height;
    }
    private View camera() { return new View(x, z, scale, yaw, tilt, base, wide(), tall()); }
    /** The block under a pixel, also on a slope. */
    private int[] ground(double px, double py) {
        var camera = camera();
        double level = base;
        double[] at = camera.ground(px, py, level);
        if (tilt < View.FLAT - 0.01) for (int i = 0; i < 6; i++) {
            level = (level + height((int) Math.floor(at[0]), (int) Math.floor(at[1]))) / 2;
            at = camera.ground(px, py, level);
        }
        int bx = (int) Math.floor(at[0]), bz = (int) Math.floor(at[1]);
        return new int[]{bx, height(bx, bz), bz};
    }
    /** Moves until this place is in the middle. */
    private void focus(double wx, double wy, double wz, double at) {
        double down = goalTilt < View.FLAT - 0.01 ? (wy - base) * Math.cos(goalTilt) / Math.sin(goalTilt) : 0;
        goalX = wx - down * Math.sin(goalYaw);
        goalZ = wz - down * Math.cos(goalYaw);
        goalScale = step(at);
        zoomX = -1;
    }
    private void fit(Collection<Marker> places) {
        if (places.isEmpty()) return;
        double west = 1e9, east = -1e9, north = 1e9, south = -1e9;
        for (var m : places) { west = Math.min(west, m.x()); east = Math.max(east, m.x()); north = Math.min(north, m.z()); south = Math.max(south, m.z()); }
        double room = Math.min((wide() - COLUMN * gui()) / (Math.hypot(east - west, south - north) * 0.8 + 200), tall() / (south - north + 200));
        focus((west + east) / 2, base, (north + south) / 2, Math.min(room, 1.5 * gui()));
    }
    private void zoom(double by, double px, double py) {
        goalScale = step(goalScale * by);
        zoomX = px;
        zoomY = py;
    }
    /** Turns to the north. In 3D, a second click goes back to the usual angle. */
    private void north() {
        boolean back = tilted() && Math.abs(goalYaw) < 1e-6;
        goalYaw = back ? View.ASIDE : 0;
        if (back) goalTilt = View.TILTED;
    }
    private boolean tilted() { return goalTilt < View.FLAT - 0.01; }
    private void tilt(boolean on) {
        // Keeps what is in the middle now.
        var middle = ground(wide() / 2.0, tall() / 2.0);
        x = goalX = middle[0] + 0.5;
        z = goalZ = middle[2] + 0.5;
        base = middle[1];
        tilt = goalTilt = on ? View.TILTED : View.FLAT;
        yaw = goalYaw = on ? View.ASIDE : 0;
        MapBook.data.worldTilted = on;
        MapBook.save();
    }
    private void move() {
        long now = System.nanoTime();
        double passed = Math.min(0.1, (now - lastFrame) / 1e9), part = 1 - Math.exp(-passed * 14);
        lastFrame = now;
        glow = Math.clamp(glow + (lit ? passed : -passed) / 0.22, 0, 1);
        dark = Math.clamp(dark + (lit && dims ? passed : -passed) / 0.22, 0, 1);
        change = Math.min(1, change + passed / 0.25);
        if (scale != goalScale) {
            // Keep the mouse anchor even on the final sub-pixel zoom step. Otherwise the
            // last frame snaps about the middle rather than about the point being zoomed.
            double next = Math.abs(goalScale / scale - 1) > 0.002 ? scale * Math.pow(goalScale / scale, part) : goalScale;
            if (zoomX >= 0) {
                var moved = camera().zoomed(next, zoomX, zoomY);
                goalX = moved.x();
                goalZ = moved.z();
                clampGoal(next);
                x = goalX;
                z = goalZ;
            }
            scale = next;
        }
        x = near(x, goalX, part, 0.02 / scale);
        z = near(z, goalZ, part, 0.02 / scale);
        // Mouse rotation events can arrive at a lower rate than rendered frames. Follow their
        // target quickly but not instantly, even across the +/- pi wrap in the heading.
        double turnPart = now - turned < 120_000_000L ? 1 - Math.exp(-passed * 45) : part;
        yaw = nearAngle(yaw, goalYaw, turnPart, 0.0002);
        tilt = near(tilt, goalTilt, turnPart, 0.0002);
    }
    /** The view at the end of the movement that is going on. */
    private View arriving() {
        if (scale == goalScale || zoomX < 0) return new View(goalX, goalZ, goalScale, yaw, tilt, base, wide(), tall());
        return camera().zoomed(goalScale, zoomX, zoomY);
    }
    private static double near(double from, double to, double part, double close) { return Math.abs(to - from) < close ? to : from + (to - from) * part; }
    static double nearAngle(double from, double to, double part, double close) {
        double delta = Math.IEEEremainder(to - from, 2 * Math.PI);
        return Math.abs(delta) < close ? to : Math.IEEEremainder(from + delta * part, 2 * Math.PI);
    }
    /** Keeps the middle on the world. The more of the world is in view, the closer it stays to the middle of the world. */
    private void clampGoal(double at) {
        var kept = kept(new View(goalX, goalZ, at, goalYaw, goalTilt, base, wide(), tall()));
        goalX = kept[0];
        goalZ = kept[1];
    }
    /** The middle of this view, or the nearest one that is allowed. It is measured along the edges of the screen, because the world can be turned. */
    static double[] kept(View view) {
        double c = Math.cos(view.yaw()), s = Math.sin(view.yaw()), midX = (World.WEST + World.EAST) / 2.0, midZ = (World.NORTH + World.SOUTH) / 2.0, halfX = (World.EAST - World.WEST) / 2.0, halfZ = (World.SOUTH - World.NORTH) / 2.0;
        double dx = view.x() - midX, dz = view.z() - midZ, wide = halfX * Math.abs(c) + halfZ * Math.abs(s), tall = halfX * Math.abs(s) + halfZ * Math.abs(c);
        double across = keep(dx * c - dz * s, -wide, wide, view.width() / 2.0 / view.scale()), down = keep(dx * s + dz * c, -tall, tall, view.height() / 2.0 / view.scale() / Math.sin(view.tilt()));
        return new double[]{Math.clamp(midX + across * c + down * s, World.WEST, World.EAST), Math.clamp(midZ - across * s + down * c, World.NORTH, World.SOUTH)};
    }
    /** At least a part of the range is always left, so the map never gets stuck. */
    static double keep(double at, double low, double high, double half) {
        double edge = Math.min(half * Math.clamp((2 * half / (high - low) - 0.3) / 0.7, 0, 1), 0.3 * (high - low));
        return Math.clamp(at, low + edge, high - edge);
    }

    // ---- Search ----

    private void searched(String text) {
        if (text.equals(query)) return;
        query = text;
        list.scroll = 0;
        menu = null;
        var words = text.toLowerCase(Locale.ROOT).replace('’', '\'').strip().split("\\s+");
        if (text.isBlank()) { rows = List.of(); matches = Set.of(); return; }
        var all = new ArrayList<Marker>(Markers.PLACES);
        for (var point : MapBook.data.points) all.add(Markers.of(point));
        var next = new ArrayList<Row>();
        String whole = String.join(" ", words);
        for (var m : all) if (has(m.name(), words) || has(m.name() + " " + m.type() + " " + group(m), words)) next.add(new Row(m, null, m.name(), m.type(), List.of(m)));
        next.sort(Comparator.comparingInt((Row r) -> { String low = r.title.toLowerCase(Locale.ROOT); return low.startsWith(whole) ? 0 : low.contains(whole) ? 1 : 2; }).thenComparingDouble(r -> away(r.place)));
        var mobs = new TreeMap<String, List<Marker>>();
        var ores = new TreeMap<String, List<Marker>>();
        var items = new TreeMap<String, List<Marker>>();
        for (var m : Markers.PLACES) {
            for (var mob : m.place().mobs()) if (has(mob.name(), words)) put(mobs, mob.name(), m);
            for (var ore : m.place().blocks()) if (has(ore, words)) put(ores, ore, m);
            for (var drop : m.place().drops()) if (has(drop.item(), words)) put(items, drop.item(), m);
            if (m.layer().equals("npc")) for (var ware : ItemBook.stock(m.name())) if (has(ItemBook.name(ware.id()), words)) put(items, ItemBook.name(ware.id()), m);
        }
        var kinds = new ArrayList<Row>();
        mobs.forEach((n, places) -> kinds.add(new Row(null, null, n, "Mob · " + count(places), places)));
        items.forEach((n, places) -> kinds.add(new Row(null, ItemBook.idOf(n), n, "Item · " + count(places), places)));
        ores.forEach((n, places) -> kinds.add(new Row(null, null, n, "Ore · " + count(places), places)));
        // What the player typed exactly comes first, whatever it is.
        kinds.sort(Comparator.comparingInt((Row r) -> r.title.equalsIgnoreCase(whole) ? 0 : r.title.toLowerCase(Locale.ROOT).startsWith(whole) ? 1 : 2));
        int few = Math.min(4, next.size());
        next.addAll(few, kinds);
        rows = List.copyOf(next.subList(0, Math.min(80, next.size())));
        var found = new HashSet<Marker>();
        for (var row : rows) found.addAll(row.places);
        matches = found;
    }
    private static void put(TreeMap<String, List<Marker>> to, String key, Marker m) {
        var list = to.computeIfAbsent(key, k -> new ArrayList<>());
        if (list.isEmpty() || list.getLast() != m) list.add(m);
    }
    private static String count(List<Marker> places) { return places.size() == 1 ? "1 place" : places.size() + " places"; }
    private static String group(Marker m) { return Places.GROUPS.getOrDefault(m.layer(), "waypoint"); }
    private static boolean has(String text, String[] words) {
        String low = text.toLowerCase(Locale.ROOT);
        for (var word : words) if (!low.contains(word)) return false;
        return true;
    }
    private double away(Marker m) {
        var player = Surveyor.here(minecraft) ? minecraft.player : null;
        return player == null ? Math.hypot(m.x() - x, m.z() - z) : Math.hypot(m.x() + 0.5 - player.getX(), m.z() + 0.5 - player.getZ());
    }
    /** The results stay beside the details of a place, until those are closed. */
    private boolean searching() { return !query.isBlank() && form == null && (search.isFocused() || selected != null); }

    private void select(Marker m, boolean travel) {
        selected = m;
        form = null;
        name.setVisible(false);
        for (var box : spot) box.setVisible(false);
        info.scroll = 0;
        menu = null;
        setFocused(null);
        if (m != null && travel) focus(m.x() + 0.5, m.y(), m.z() + 0.5, Math.max(goalScale, 1.2 * gui()));
    }
    private void choose(Row row) {
        if (row.place != null) { finding = null; listing = false; select(row.place, true); }
        else find(row.title, row.places);
        search.setValue("");
    }
    private void find(String title, List<Marker> places) {
        listing = false;
        list.scroll = 0;
        finding = new Finding(title, places.stream().sorted(Comparator.comparingDouble(this::away)).toList());
        select(null, false);
        fit(places);
    }
    private void edit(Form next) {
        form = next;
        menu = null;
        selected = null;
        name.setVisible(true);
        name.setValue(next.old == null ? "" : next.old.name());
        for (var box : spot) box.setVisible(true);
        fill();
        setFocused(name);
    }
    private void fill() {
        int[] at = {form.x, form.y, form.z};
        for (int i = 0; i < 3; i++) spot[i].setValue("" + at[i]);
    }
    /** All three numbers in one box go to their own boxes. */
    private void pasted(String text) {
        var parts = text.strip().split("[\\s,;/]+");
        if (parts.length != 3 || !Stream.of(parts).allMatch(p -> p.matches(NUMBER))) return;
        for (int i = 0; i < 3; i++) spot[i].setValue(parts[i]);
    }
    private static final String NUMBER = "-?\\d{1,8}(?:\\.\\d{1,20})?";
    /** The numbers in the boxes, or null after telling what is wrong. Without a height it is the one of the land. */
    private int[] spot() {
        int[] at = new int[3];
        for (int i : new int[]{0, 2, 1}) {
            String text = spot[i].getValue().strip();
            if (i == 1 && text.isEmpty()) { at[1] = height(at[0], at[2]); continue; }
            if (text.matches(NUMBER)) at[i] = (int) Math.floor(Double.parseDouble(text));
            if (!text.matches(NUMBER) || Math.abs(at[i]) > (i == 1 ? 4096 : 30_000_000)) {
                setFocused(spot[i]);
                say("Enter a number for " + AXES[i] + ", such as " + (i == 1 ? "64." : "-120."));
                return null;
            }
        }
        return at;
    }
    private void saveForm() {
        String label = name.getValue().strip();
        if (label.isEmpty()) label = "Waypoint " + (MapBook.data.points.size() + 1);
        int[] at = spot();
        if (at == null) return;
        var old = form.old;
        var point = new MapBook.Point(label, at[0], at[1], at[2], form.color, false, form.icon);
        boolean moved = at[0] != form.x || at[2] != form.z, leads = old != null && leadsTo(Markers.of(old));
        String error = old == null ? MapBook.add(point) : MapBook.replace(old, point);
        if (!error.isEmpty()) { say(error); return; }
        MapBook.show(MapBook.OWN, true);
        // The way there follows.
        if (leads) lead(label, at[0], at[1], at[2]);
        select(Markers.of(point), moved);
        say("Saved " + label + ".");
    }
    private void say(String text) { message = text; messageUntil = System.currentTimeMillis() + 4000; }
    private void copy(int bx, int by, int bz) {
        minecraft.keyboardHandler.setClipboard(bx + " " + by + " " + bz);
        say("Copied " + bx + " " + by + " " + bz + ".");
    }
    private void lead(String to, int bx, int by, int bz) {
        String error = MapSupport.lead(to, bx, by, bz);
        say(error.isEmpty() ? "Waypoint set: " + to + "." : error);
    }
    private static boolean leadsTo(Marker m) {
        var target = DestinationGuide.current();
        return target != null && target.x() == m.x() && target.z() == m.z();
    }

    // ---- Input ----

    private Hit at(double mx, double my) {
        for (int i = hits.size() - 1; i >= 0; i--) if (hits.get(i).contains(mx, my)) return hits.get(i);
        return null;
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        var hit = at(event.x(), event.y());
        if (hit == null || menu == null) if (super.mouseClicked(event, doubleClick)) return true;
        if (hit != null) {
            var run = event.isLeftMouse() ? hit.click : event.isRightMouse() ? hit.alt : null;
            if (run != null) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
                run.run();
            }
            return true;
        }
        if (menu != null) { menu = null; return true; }
        if (form == null) setFocused(null);
        if (doubleClick && event.isLeftMouse() && tapped != null && Math.hypot(event.x() - tapped[0], event.y() - tapped[1]) < 4) {
            tapped = null;
            quick(event);
            return true;
        }
        tapped = event.isLeftMouse() ? new double[]{event.x(), event.y()} : null;
        pressed = event.button();
        grabbed = hovered;
        dragged = 0;
        if (event.isRightMouse() && tilted()) pivot();
        return true;
    }
    /** Where the last left click on the map was, for a second one in the same place. */
    private double[] tapped;
    /** A double click leads to the icon or the land under the mouse. It takes the place of the waypoint before it. */
    private void quick(MouseButtonEvent event) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
        if (hovered != null) { select(hovered, false); lead(hovered.name(), hovered.x(), hovered.y(), hovered.z()); return; }
        var land = ground(event.x() * gui(), event.y() * gui());
        lead("Map point", land[0], land[1], land[2]);
    }
    /** The map will turn around the land in the middle of the screen, and not around something above or below it. Nothing moves yet. */
    private void pivot() {
        int height = ground(wide() / 2.0, tall() / 2.0)[1];
        var at = camera().ground(wide() / 2.0, tall() / 2.0, height);
        var kept = kept(new View(at[0], at[1], scale, yaw, tilt, height, wide(), tall()));
        if (Math.hypot(kept[0] - at[0], kept[1] - at[1]) > 0.5) return;
        x = goalX = at[0];
        z = goalZ = at[1];
        base = height;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (pressed == -1 || pressed != event.button()) return super.mouseDragged(event, dx, dy);
        dragged += Math.abs(dx) + Math.abs(dy);
        double px = dx * gui(), py = dy * gui();
        if (event.isLeftMouse()) {
            double across = px / scale, down = py / scale / Math.sin(tilt);
            goalX -= across * Math.cos(yaw) + down * Math.sin(yaw);
            goalZ -= -across * Math.sin(yaw) + down * Math.cos(yaw);
            clampGoal(scale);
            x = goalX;
            z = goalZ;
            if (goalScale != scale) { goalScale = step(scale); zoomX = -1; }
        } else if (event.isRightMouse() && dragged > 4) {
            goalYaw = Math.IEEEremainder(goalYaw - px / wide() * Math.PI, 2 * Math.PI);
            if (tilted()) goalTilt = Math.clamp(goalTilt + py / tall() * 2, View.LOWEST, View.STEEPEST);
            else yaw = goalYaw; // preserve the direct drag of the separate flat-map mode
            turned = System.nanoTime();
        }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (pressed == -1 || pressed != event.button()) return super.mouseReleased(event);
        pressed = -1;
        if (dragged > 4) return true;
        if (event.isLeftMouse()) {
            if (grabbed != null) select(grabbed, false);
            else if (form == null) selected = null;
        } else if (event.isRightMouse()) {
            if (grabbed != null) { select(grabbed, false); return true; }
            var land = ground(event.x() * gui(), event.y() * gui());
            menu = new int[]{(int) event.x(), (int) event.y(), land[0], land[1], land[2]};
        }
        return true;
    }
    /**
     * The area of the place whose details are open stands out and the rest gets darker. Without one, it is the area under the mouse, and the rest
     * only gets darker once the map is near enough. Until the mouse has moved, it is the area the player is in.
     */
    private void light(boolean onMap, double px, double py) {
        if (from == null) from = new double[]{px, py};
        else if (!moved) moved = Math.hypot(px - from[0], py - from[1]) > 3 * gui();
        boolean close = goalScale / gui() > (dims ? 0.85 : 0.9);
        int next = area;
        if (selected != null) next = pointed = Areas.number(selected.x(), selected.z());
        else if (!moved) next = pointed = Surveyor.here(minecraft) ? Areas.number(minecraft.player.getBlockX(), minecraft.player.getBlockZ()) : 0;
        // It stays while the map moves, while the mouse is on a panel, and past the edge of the world.
        else if (onMap && pressed == -1 && menu == null) {
            var land = ground(px, py);
            int under = Areas.number(land[0], land[2]);
            long now = System.nanoTime();
            if (under != pointed) { pointed = under; pointedSince = now; }
            if (under != 0 && now - pointedSince >= 90_000_000L) next = under;
        }
        // Somewhere else on the map, all of it stays bright.
        dims = selected != null || close && next != 0 && inSight(next);
        lit = next != 0;
        if (next == 0 || next == area) return;
        if (glow <= 0) { before = next; change = 1; }
        else if (next == before) { before = area; change = 1 - change; }
        else { if (change > 0.5) before = area; change = 0; }
        area = next;
    }
    private boolean inSight(int area) {
        var camera = camera();
        for (int i = 0; i < 100; i++) {
            var at = camera.ground((i % 10 + 0.5) / 10 * wide(), (i / 10 + 0.5) / 10 * tall(), base);
            if (Areas.number((int) Math.floor(at[0]), (int) Math.floor(at[1])) == area) return true;
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        var hit = at(mx, my);
        if (hit != null || search.isMouseOver(mx, my)) {
            for (var pane : List.of(list, info)) if (pane.left >= 0 && mx >= pane.left && mx < pane.left + COLUMN) pane.scroll = Math.clamp(pane.scroll - Math.round(vertical * 24), 0, Math.max(0, pane.content - (pane.bottom - pane.top)));
            return true;
        }
        zoom(Math.pow(1.3, vertical), mx * gui(), my * gui());
        return true;
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (form != null && getFocused() instanceof EditBox box && box != search) {
            if (key == InputConstants.KEY_RETURN) { saveForm(); return true; }
            if (key == InputConstants.KEY_ESCAPE) { select(null, false); return true; }
            if (key == InputConstants.KEY_TAB) {
                var boxes = List.of(name, spot[0], spot[1], spot[2]);
                var next = boxes.get((boxes.indexOf(box) + (event.hasShiftDown() ? 3 : 1)) % 4);
                box.setHighlightPos(box.getCursorPosition());
                setFocused(next);
                next.moveCursorToEnd(false);
                next.setHighlightPos(0);
                return true;
            }
            box.keyPressed(event);
            return true;
        }
        if (search.isFocused()) {
            if (key == InputConstants.KEY_ESCAPE) { if (query.isEmpty()) setFocused(null); else search.setValue(""); return true; }
            if (key == InputConstants.KEY_RETURN) { if (!rows.isEmpty()) choose(rows.getFirst()); return true; }
            search.keyPressed(event);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && (menu != null || selected != null || finding != null || listing)) {
            if (menu != null) menu = null; else if (selected != null) selected = null; else { finding = null; listing = false; }
            return true;
        }

        if (MapKeys.closes(event)) { onClose(); return true; }
        if (form == null && (MapKeys.pins(event) || MapKeys.adds(event)) && at(mouseX, mouseY) == null && !search.isMouseOver(mouseX, mouseY)) {
            pinned(MapKeys.pins(event));
            return true;
        }
        double step = 90 * gui() / scale;
        if (event.isLeft() || event.isRight() || event.isUp() || event.isDown()) {
            double across = event.isRight() ? step : event.isLeft() ? -step : 0, down = (event.isDown() ? step : event.isUp() ? -step : 0) / Math.sin(tilt);
            goalX += across * Math.cos(yaw) + down * Math.sin(yaw);
            goalZ += -across * Math.sin(yaw) + down * Math.cos(yaw);
            clampGoal(goalScale);
            return true;
        }
        switch (key) {
            case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> zoom(1.4, wide() / 2.0, tall() / 2.0);
            case InputConstants.KEY_MINUS -> zoom(1 / 1.4, wide() / 2.0, tall() / 2.0);
            case InputConstants.KEY_SLASH, InputConstants.KEY_F -> { setFocused(search); return true; }
            case InputConstants.KEY_HOME, InputConstants.KEY_SPACE -> home();
            case InputConstants.KEY_V -> tilt(!tilted());
            default -> { return super.keyPressed(event); }
        }
        return true;
    }
    /** The keys for waypoints save what is under the mouse, at once or after the form. */
    private void pinned(boolean quick) {
        var land = ground(mouseX * gui(), mouseY * gui());
        if (!quick) { edit(new Form(null, land[0], land[1], land[2], SWATCHES[4])); return; }
        boolean icon = hovered != null && hovered.point() == null;
        String label = icon ? hovered.name() : MapBook.nextPin(), error = icon ? MapBook.pin(label, hovered.x(), hovered.y(), hovered.z()) : MapBook.pin(label, land[0], land[1], land[2]);
        if (error.isEmpty()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
        say(error.isEmpty() ? "Saved " + label + "." : error);
    }
    private void home() {
        if (Surveyor.here(minecraft)) {
            var feet = Surveyor.standing(minecraft, 1);
            focus(feet.x, feet.y, feet.z, Math.max(goalScale, gui()));
        }
        else say("You are not in the main world right now.");
    }

    // ---- Drawing ----

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        move();
        hits.clear();
        double gui = gui();
        int mx = g.mouseX(), my = g.mouseY();
        mouseX = mx;
        mouseY = my;
        g.fill(0, 0, width, height, FOG);
        Markers.pixels(g, gui, () -> map(g, gui, mx * gui, my * gui));
        g.nextStratum();
        if (tilted() && mosaic.loading()) g.centeredText(font, "Loading 3D map…", width / 2, height / 2 - 4, TEXT);
        heading(g);
        boolean room = width >= (selected != null && searching() ? beside() : LEFT) + COLUMN + LAYERS + 24;
        left(g);
        if (room || form == null && selected == null && finding == null && !listing && !searching()) layers(g);
        buttons(g);
        bottom(g, mx, my);
        super.extractRenderState(g);
        if (menu != null) { g.nextStratum(); menu(g); }
        var over = at(mx, my);
        boolean onMap = over == null && !search.isMouseOver(mx, my);
        light(onMap, mx * gui, my * gui);
        if (!onMap || pressed != -1) hovered = null;
        if (over != null && !over.tip.isEmpty()) g.setComponentTooltipForNextFrame(font, over.tip, mx, my);
        else if (hovered != null && hovered != selected && menu == null) { g.nextStratum(); card(g, hovered, mx, my); }
    }

    private void map(GuiGraphicsExtractor g, double gui, double mx, double my) {
        var camera = camera();
        var land = Surveyor.land();
        boolean deep = tilted(), turning = Math.abs(yaw - goalYaw) > 1e-9 || Math.abs(tilt - goalTilt) > 1e-9 || (deep ? System.nanoTime() - turned < 120_000_000L : pressed == InputConstants.MOUSE_BUTTON_RIGHT && dragged > 4);
        int color = glow > 0 ? Shade.area(area, before, change * change * (3 - 2 * change), glow * glow * (3 - 2 * glow), dark * dark * (3 - 2 * dark), 0.86 + 0.14 * Math.sin(System.nanoTime() / 6e8)) : Shade.EVEN;
        // While it zooms or moves on its own, the place where it will stop is drawn already.
        if (deep) {
            var next = turning ? camera : arriving();
            mosaic.follow(land, camera, next, turning, pressed == InputConstants.MOUSE_BUTTON_RIGHT,
                    leafOpacity(MapBook.data.clearLeaves, camera.scale(), camera.height()),
                    leafOpacity(MapBook.data.clearLeaves, next.scale(), next.height()));
            mosaic.draw(g, camera, color);
        } else above(g, land, camera, turning, color);
        g.nextStratum();
        if (glow > 0) {
            curtain(g, land, camera, gui, area, glow * change);
            if (change < 1 && before != area) curtain(g, land, camera, gui, before, glow * (1 - change));
        }
        MapLine.Placer placer = (px, py, pz) -> new double[]{camera.left(px, pz), camera.top(px, py, pz)};
        var frame = new MapLine.Frame(0, 0, wide(), tall());
        regions(g, camera, gui);
        var brush = Markers.brush(g);
        if (selected != null && selected.place() != null) for (var id : selected.place().flights()) {
            var to = Places.byId(id);
            if (to == null) continue;
            var a = placer.at(selected.x() + 0.5, selected.y(), selected.z() + 0.5);
            var b = placer.at(to.x() + 0.5, to.y(), to.z() + 0.5);
            brush.line(a[0], a[1], b[0], b[1], gui * 1.4, 0xC00D1418);
            brush.line(a[0], a[1], b[0], b[1], gui * 0.7, 0xFF85B9ED);
        }
        float part = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        var feet = Surveyor.here(minecraft) ? Surveyor.standing(minecraft, part) : null;
        var you = feet == null ? null : placer.at(feet.x, feet.y, feet.z);
        MapLine.draw(placer, frame, gui * 1.4, brush, you);
        pins(g, placer, gui, mx, my);
        if (you != null) Markers.you(g, minecraft.player, you[0], you[1], 16 * (int) Math.max(1, Math.round(gui * 0.6)), 8 * (int) Math.max(1, Math.round(gui * 1.4)), Markers.facing(camera, minecraft.player.getViewYRot(part)));
    }
    /** The map straight from above. */
    private void above(GuiGraphicsExtractor g, Terrain land, View camera, boolean turning, int color) {
        // Turning needs a new picture for every frame, so those are painted with fewer pixels.
        var want = turning ? new View(x, z, scale / 2, yaw, tilt, base, wide() / 2 + 16, tall() / 2 + 16) : camera.sized(wide() + 2 * MARGIN, tall() + 2 * MARGIN);
        var shown = canvas.view();
        if (!turning && shown != null && shown.scale() == want.scale() && shown.sameAngle(want) && shown.width() == want.width() && shown.height() == want.height()
                && Math.abs(camera.left(shown.x(), shown.z()) - wide() / 2.0) < MARGIN * 0.4 && Math.abs(camera.top(shown.x(), shown.base(), shown.z()) - tall() / 2.0) < MARGIN * 0.4) want = shown;
        canvas.want(land, want);
        shown = canvas.view();
        if (shown != null) {
            double ratio = scale / shown.scale(), w = shown.width() * ratio, h = shown.height() * ratio;
            int left = (int) Math.round(camera.left(shown.x(), shown.z()) - w / 2), top = (int) Math.round(camera.top(shown.x(), shown.base(), shown.z()) - h / 2);
            canvas.draw(g, left, top, left + (int) Math.round(w), top + (int) Math.round(h), 0, 0, shown.width(), shown.height(), color);
        }
    }
    /** In 3D, light rises from the border of the area that stands out. */
    private void curtain(GuiGraphicsExtractor g, Terrain land, View camera, double gui, int area, double glow) {
        // Up close, the edge on the ground is enough.
        double near = Math.clamp((4.5 - scale * 1080 / tall()) / 2.5, 0, 1), high = Math.clamp(16 * scale * Math.cos(tilt), 0, 34 * gui) * glow;
        if (high < 2 || near == 0) return;
        var border = Areas.border(area, scale < 1.2 ? 8 : 4, land);
        var all = new float[border.length / 5 * 4];
        int n = 0;
        for (int i = 0; i < border.length; i += 5) {
            double x0 = camera.left(border[i], border[i + 1]), y0 = camera.top(border[i], border[i + 4] + 1, border[i + 1]), x1 = camera.left(border[i + 2], border[i + 3]), y1 = camera.top(border[i + 2], border[i + 4] + 1, border[i + 3]);
            if (Math.max(x0, x1) < 0 || Math.min(x0, x1) > wide() || Math.max(y0, y1) < 0 || Math.min(y0, y1) - high > tall()) continue;
            all[n++] = (float) x0; all[n++] = (float) y0; all[n++] = (float) x1; all[n++] = (float) y1;
        }
        Shade.curtain(g, all, n / 4, (float) high, (int) (glow * near * 0x68) << 24 | Areas.ALL.get(area - 1).color());
    }
    /** The name of the area that stands out. */
    private void heading(GuiGraphicsExtractor g) {
        if (glow < 0.02) return;
        // Darker behind it, so that every colour can be read.
        heading(g, area, glow * change, glow);
        if (change < 1 && before != area) heading(g, before, glow * (1 - change), 0);
    }
    private void heading(GuiGraphicsExtractor g, int area, double glow, double dark) {
        var shown = Areas.ALL.get(area - 1);
        String text = shown.name().toUpperCase(Locale.ROOT);
        // Between the panels, and below them on a small screen.
        int from = Math.max(LEFT + COLUMN + 118, info.left + COLUMN + 8), to = width - LAYERS - 12, w = font.width(text), size = to - from >= w * 3 + 16 ? 3 : 2, half = w * size / 2;
        boolean beside = to - from >= w * size + 16;
        int middle = beside ? Math.clamp(width / 2, from + half, to - half) : Math.max(half + 8, Math.min(width / 2, (MapBook.data.layersOpen ? to : width) - half - 8)), alpha = (int) (Math.clamp(glow, 0.03, 1) * 255) << 24;
        if (dark > 0) g.fillGradient(0, 0, width, beside ? 52 : 66, (int) (dark * 0xB0) << 24 | 0x0B1115, 0x0B1115);
        g.pose().pushMatrix();
        g.pose().translate(middle, beside ? 9 : 30);
        g.pose().scale(size, size);
        g.text(font, text, -w / 2, 0, alpha | shown.color(), true);
        g.pose().popMatrix();
    }

    private void regions(GuiGraphicsExtractor g, View camera, double gui) {
        double seen = scale / gui;
        if (seen > 0.6) return;
        float size = (float) Math.max(1, Math.round(gui));
        for (var region : Areas.ALL) {
            if (lit && dims && region == Areas.ALL.get(area - 1)) continue;
            String text = region.name().toUpperCase(Locale.ROOT);
            g.pose().pushMatrix();
            g.pose().translate((float) Math.round(camera.left(region.x(), region.z())), (float) Math.round(camera.top(region.x(), region.y(), region.z())));
            g.pose().scale(size, size);
            int w = font.width(text);
            g.fill(-w / 2 - 4, -7, w - w / 2 + 4, 6, 0x90101A20);
            g.text(font, text, -w / 2, -4, 0xFF000000 | region.color(), true);
            g.pose().popMatrix();
        }
    }

    private void pins(GuiGraphicsExtractor g, MapLine.Placer placer, double gui, double mx, double my) {
        var list = finding != null ? finding.places : Markers.shown();
        boolean typing = searching();
        var target = DestinationGuide.current();
        int large = 16 * (int) Math.max(1, Math.round(gui * 0.62)), small = scale / gui < 0.8 ? 16 * (int) Math.max(1, Math.round(gui * 0.34)) : large;
        double seen = scale / gui, best = 1e9;
        Marker next = null;
        long now = System.currentTimeMillis() / 1000;
        var labels = new ArrayList<Runnable>();
        var timers = new ArrayList<Runnable>();
        var all = new LinkedHashSet<Marker>(list);
        if (typing) all.addAll(matches);
        if (selected != null) all.add(selected);
        for (var m : all) {
            var at = placer.at(m.x() + 0.5, m.y(), m.z() + 0.5);
            int px = (int) Math.round(at[0]), py = (int) Math.round(at[1]), size = m.minor() && finding == null ? small : large;
            if (px < -large || py < -large || px > wide() + large || py > tall() + large) continue;
            boolean faded = typing && !matches.contains(m) && m != selected;
            if (m == selected || m == hovered) {
                size = large + (m == selected ? 16 : 0);
                int half = size / 2 + (int) Math.round(gui), line = (int) Math.max(1, Math.round(gui / 2));
                g.fill(px - half, py - half, px + half, py + half, m == selected ? 0xFFFFDA87 : 0xFF66CABB);
                g.fill(px - half + line, py - half + line, px + half - line, py + half - line, 0xFF0D1418);
            }
            Markers.icon(g, m.icon(), faded ? 0x50FFFFFF & m.tint() : m.tint(), px, py, size);
            // Something that the search did not find can still be opened, but never instead of what it found.
            double far = Math.max(Math.abs(mx - at[0]), Math.abs(my - at[1])), rank = faded ? far + 1e6 : far;
            if (far <= size / 2.0 + gui && rank < best) { best = rank; next = m; }
            if (faded) continue;
            int above = py - size / 2, below = py + size / 2;
            if (m.mine() != null) {
                var state = m.mine().at(now);
                timers.add(() -> timer(g, state.open(), state.remaining(), px, above, gui));
            }
            if (m == selected || (m.minor() || m.layer().equals("flight") ? seen >= 2.6 : seen >= 0.9)) labels.add(() -> tag(g, m.name(), px, below, false, TEXT, gui));
        }
        labels.forEach(Runnable::run);
        // Nothing covers the time until a mine opens.
        if (!timers.isEmpty()) g.nextStratum();
        timers.forEach(Runnable::run);
        hovered = next;
        if (target == null) return;
        var at = placer.at(target.x() + 0.5, target.y(), target.z() + 0.5);
        double edge = large;
        int px = (int) Math.round(Math.clamp(at[0], edge, wide() - edge)), py = (int) Math.round(Math.clamp(at[1], edge, tall() - edge));
        Markers.icon(g, Markers.FLAG, target.color(), px + large / 4, py - large * 3 / 4, large);
    }
    static String clock(int seconds) { return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60); }
    /** The time until a mine opens, or in green until it closes, in a large box above its icon. */
    private void timer(GuiGraphicsExtractor g, boolean open, int seconds, int px, int bottom, double gui) {
        String text = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        float size = (float) Math.max(1, Math.round(gui * 1.2));
        int w = font.width(text), left = -w / 2 - 5, right = w - w / 2 + 4;
        g.pose().pushMatrix();
        g.pose().translate(px, bottom);
        g.pose().scale(size, size);
        g.fill(left, -18, right, -2, open ? 0xFF3F8A5A : 0xFF3A4A52);
        g.fill(left + 1, -17, right - 1, -3, 0xF010181D);
        g.text(font, text, -w / 2, -14, open ? OPEN : 0xFFFFFFFF, true);
        g.pose().popMatrix();
    }
    private void tag(GuiGraphicsExtractor g, String text, int px, int py, boolean above, int color, double gui) {
        float size = (float) Math.max(1, Math.round(gui * 0.6));
        int w = font.width(text);
        g.pose().pushMatrix();
        g.pose().translate(px, py);
        g.pose().scale(size, size);
        int top = above ? -13 : 2;
        g.fill(-w / 2 - 3, top, w - w / 2 + 3, top + 12, 0xD0101A20);
        g.text(font, text, -w / 2, top + 2, color, false);
        g.pose().popMatrix();
    }

    // ---- Panels ----

    private static List<Component> tip(String... lines) {
        var result = new ArrayList<Component>();
        for (int i = 0; i < lines.length; i++) if (!lines[i].isEmpty()) result.add(i == 0 ? Component.literal(lines[i]) : Component.literal(lines[i]).withColor(0x9DB0B5));
        return result;
    }
    private void panel(GuiGraphicsExtractor g, int px, int py, int w, int h) {
        g.fill(px - 1, py - 1, px + w + 1, py + h + 1, 0xFF0D1418);
        g.fill(px, py, px + w, py + h, BACK);
        g.fill(px, py, px + w, py + 2, EDGE);
        hits.add(new Hit(px, py, w, h, List.of(), null, null));
    }
    private boolean over(GuiGraphicsExtractor g, Hit hit) { return hit.contains(g.mouseX(), g.mouseY()) && (menu == null || hits.getLast() != hit); }
    private void button(GuiGraphicsExtractor g, int px, int py, int w, String label, int color, List<Component> tip, Runnable click) {
        var hit = new Hit(px, py, w, 16, tip, click, null);
        if (!add(hit)) return;
        boolean lit = over(g, hit);
        g.fill(px, py, px + w, py + 16, lit ? EDGE : LINE);
        g.fill(px + 1, py + 1, px + w - 1, py + 15, lit ? 0xFF2C4048 : BOX);
        g.centeredText(font, label, px + w / 2, py + 4, color);
    }
    /** While the contents of a panel are drawn, only the part in view can be clicked. */
    private Pane clipped;
    private boolean add(Hit hit) {
        if (clipped == null) { hits.add(hit); return true; }
        int top = Math.max(hit.y, clipped.top), bottom = Math.min(hit.y + hit.h, clipped.bottom);
        if (bottom <= top) return false;
        hits.add(new Hit(hit.x, top, hit.w, bottom - top, hit.tip, hit.click, hit.alt));
        return true;
    }
    private String cut(String text, int w) { return font.width(text) <= w ? text : font.plainSubstrByWidth(text, Math.max(0, w - 6)) + "…"; }

    private void left(GuiGraphicsExtractor g) {
        list.left = info.left = -1;
        if (!query.isEmpty()) {
            // Next to the text, so that it can be cleared without the keyboard.
            hits.add(new Hit(LEFT + COLUMN + 2, 6, 14, 18, tip("Clear the search"), () -> { search.setValue(""); setFocused(null); }, null));
            g.fill(LEFT + COLUMN + 2, 6, LEFT + COLUMN + 16, 24, BACK);
            g.centeredText(font, "x", LEFT + COLUMN + 9, 11, TEXT);
        }
        int own = MapBook.data.points.size() + (DestinationGuide.current() == null ? 0 : 1);
        boolean wide = width >= LEFT + COLUMN + LAYERS + 120;
        button(g, LEFT + COLUMN + 20, 7, wide ? 92 : 18, wide ? "Waypoints (" + own + ")" : "≡", listing ? GOLD : TEXT, tip("Your waypoints", "See, edit and remove them in one list"), () -> {
            boolean open = !listing || selected != null || form != null;
            select(null, false);
            finding = null;
            listing = open;
        });
        if (form != null) { form(g); return; }
        boolean typing = searching();
        if (typing) pane(g, list, LEFT, 4, null, (px, py, w) -> results(g, px, py, w));
        else if (selected == null && (finding != null || listing)) pane(g, list, LEFT, 24, px -> {
            g.text(font, cut(finding == null ? "Your waypoints" : finding.title, COLUMN - 32), px, BELOW + 7, TEXT, true);
            button(g, LEFT + COLUMN - 20, BELOW + 4, 16, "x", TEXT, tip(finding == null ? "Close the list" : "Show all layers again"), () -> { finding = null; listing = false; list.scroll = 0; });
        }, (px, py, w) -> finding == null ? waypoints(g, px, py, w) : list(g, finding.places, px, py, w));
        if (selected == null) return;
        var shown = selected;
        pane(g, info, typing ? beside() : LEFT, 34, px -> header(g, shown, px, COLUMN - 12), (px, py, w) -> details(g, shown, px, py, w));
    }
    /** Where the details are while the search results are at the left. */
    private int beside() { return Math.min(LEFT + COLUMN + 8, width - COLUMN - 6); }
    @FunctionalInterface private interface Body { int draw(int px, int py, int w); }
    private void pane(GuiGraphicsExtractor g, Pane pane, int left, int head, java.util.function.IntConsumer top, Body body) {
        int h = Math.min(height - BELOW - 8, head + Math.max(pane.content, 14) + 4), px = left + 6, w = COLUMN - 12;
        pane.left = left;
        panel(g, left, BELOW, COLUMN, h);
        if (top != null) top.accept(px);
        pane.top = BELOW + head;
        pane.bottom = BELOW + h - 2;
        int view = pane.bottom - pane.top;
        pane.scroll = Math.clamp(pane.scroll, 0, Math.max(0, pane.content - view));
        g.enableScissor(left, pane.top, left + COLUMN, pane.bottom);
        clipped = pane;
        int start = pane.top - pane.scroll;
        pane.content = body.draw(px, start, w) - start;
        clipped = null;
        g.disableScissor();
        if (pane.content > view) {
            int bar = Math.max(12, view * view / pane.content), at = pane.top + (view - bar) * pane.scroll / Math.max(1, pane.content - view);
            g.fill(left + COLUMN - 3, at, left + COLUMN - 1, at + bar, EDGE);
        }
    }
    private void header(GuiGraphicsExtractor g, Marker m, int px, int w) {
        double gui = gui();
        iconAt(g, m, px + 9, BELOW + 17, gui, 18);
        g.text(font, cut(m.name(), w - 44), px + 23, BELOW + 8, 0xFFF4FAF8, true);
        g.text(font, cut(m.type(), w - 44), px + 23, BELOW + 19, m.color(), false);
        button(g, px + w - 14, BELOW + 5, 16, "x", TEXT, tip(searching() ? "Close" : finding != null ? "Back to " + finding.title : listing ? "Back to your waypoints" : "Close"), () -> { selected = null; info.scroll = 0; });
    }
    /** The icon in the middle of this spot, as large as whole pixels of the drawing allow. */
    private void iconAt(GuiGraphicsExtractor g, Marker m, int cx, int cy, double gui, int room) {
        int size = 16 * Math.max(1, (int) (room * gui / 16));
        Markers.pixels(g, gui, () -> Markers.icon(g, m.icon(), m.tint(), (int) Math.round(cx * gui), (int) Math.round(cy * gui), size));
    }

    private int row(GuiGraphicsExtractor g, int px, int py, int w, Marker icon, String item, String title, String about, String right, Runnable click) {
        var hit = new Hit(px - 3, py, w + 6, 24, List.of(), click, null);
        if (!add(hit)) return py + 24;
        if (over(g, hit)) g.fill(px - 3, py, px + w + 3, py + 24, 0x30FFFFFF);
        if (icon != null) iconAt(g, icon, px + 8, py + 12, gui(), 16);
        else if (item != null) ItemBook.icon(g, item, px, py + 4);
        else {
            g.fill(px + 1, py + 5, px + 15, py + 19, BOX);
            g.centeredText(font, title.substring(0, 1), px + 8, py + 8, TITLE);
        }
        g.text(font, cut(title, w - 24 - font.width(right)), px + 20, py + 3, TEXT, false);
        g.text(font, cut(about, w - 22), px + 20, py + 13, DIM, false);
        g.text(font, right, px + w - font.width(right), py + 3, GOLD, false);
        return py + 24;
    }
    private int results(GuiGraphicsExtractor g, int px, int py, int w) {
        if (rows.isEmpty()) { g.text(font, "Nothing found", px, py + 3, DIM, false); return py + 14; }
        for (var row : rows) py = row(g, px, py, w, row.place, row.item, row.title, row.about, row.place == null ? "" : Markers.distance(away(row.place)), () -> choose(row));
        return py;
    }
    private int list(GuiGraphicsExtractor g, List<Marker> places, int px, int py, int w) {
        if (places.isEmpty()) return wrapped(g, finding.title.equals(CRAFTS) ? "Nothing is missing. Pin a craft in the item list, and the places that drop or sell its materials appear here." : "No place on the map is known for this.", px, py, w);
        for (var m : places) py = row(g, px, py, w, m, null, m.name(), m.type(), Markers.distance(away(m)), () -> select(m, true));
        return py;
    }
    private void delete(MapBook.Point point) {
        deletedAt = MapBook.data.points.indexOf(point);
        deleted = point;
        say(MapBook.remove(point).isEmpty() ? "Deleted " + point.name() + "." : "Could not save this.");
    }
    private void stopLeading() {
        String error = MapSupport.cancel();
        say(error.isEmpty() ? "Waypoint removed." : error);
    }
    /** A place with a button at its right end that removes it, and maybe one that changes it. */
    private int removable(GuiGraphicsExtractor g, int px, int py, int w, Marker m, String about, String tip, Runnable open, Runnable edit, Runnable remove) {
        if (edit != null) button(g, px + w - 46, py + 4, 28, "Edit", TEXT, tip("Change its name, coordinates, color or icon"), edit);
        int next = row(g, px, py, w - (edit == null ? 20 : 50), m, null, m.name(), about, Surveyor.here(minecraft) ? Markers.distance(away(m)) : "", open);
        button(g, px + w - 16, py + 4, 16, "x", 0xFFFF9990, tip(tip), remove);
        return next;
    }
    /** The destination, what the player saved and where they died, each with a way to remove it. */
    private int waypoints(GuiGraphicsExtractor g, int px, int py, int w) {
        var target = DestinationGuide.current();
        var points = MapBook.data.points;
        if (deleted != null) {
            var back = deleted;
            button(g, px, py + 2, w, cut("Undo: " + back.name(), w - 8), GOLD, tip("Bring back what you deleted last"), () -> {
                String error = MapBook.restore(back, deletedAt);
                say(error.isEmpty() ? "Restored " + back.name() + "." : error);
                deleted = null;
            });
            py += 21;
        }
        if (target != null) {
            py = title(g, "Leading you to", px, py);
            var place = Markers.PLACES.stream().filter(m -> m.x() == target.x() && m.z() == target.z()).findFirst()
                    .orElseGet(() -> Markers.of(new MapBook.Point(target.name(), target.x(), target.y(), target.z(), target.color() & 0xFFFFFF, false)));
            py = removable(g, px, py, w, place, target.x() + ", " + target.y() + ", " + target.z(), "Stop leading me there", () -> focus(target.x() + 0.5, target.y(), target.z() + 0.5, Math.max(goalScale, 1.2 * gui())), null, this::stopLeading);
        }
        for (boolean death : new boolean[]{false, true}) {
            var some = points.stream().filter(p -> p.death() == death).toList();
            if (some.isEmpty()) continue;
            py = title(g, death ? "Deaths" : "Saved (" + some.size() + ")", px, py);
            for (var point : some) {
                var m = Markers.of(point);
                py = removable(g, px, py, w, m, point.x() + ", " + point.y() + ", " + point.z(), "Delete this waypoint", () -> select(m, true), death ? null : () -> edit(new Form(point, point.x(), point.y(), point.z(), point.color())), () -> delete(point));
            }
        }
        return points.isEmpty() && target == null ? wrapped(g, "No waypoints yet. Double-click the map or an icon to go there, or right-click the map to save one.", px, py, w) : py + 2;
    }
    private int wrapped(GuiGraphicsExtractor g, String text, int px, int py, int w) {
        for (var line : font.split(Component.literal(text), w)) { g.text(font, line, px, py + 2, DIM, false); py += 10; }
        return py + 3;
    }
    private int title(GuiGraphicsExtractor g, String text, int px, int py) {
        g.text(font, text, px, py + 6, TITLE, false);
        return py + 17;
    }

    private int details(GuiGraphicsExtractor g, Marker m, int px, int py, int w) {
        int half = (w - 4) / 2;
        if (m.mine() != null) {
            var state = m.mine().at(System.currentTimeMillis() / 1000);
            g.fill(px, py, px + w, py + 26, BOX);
            g.text(font, state.open() ? "Open now, closes in" : "Opens in", px + 6, py + 4, DIM, false);
            g.text(font, clock(state.remaining()), px + 6, py + 14, state.open() ? OPEN : GOLD, true);
            String cycle = "every " + m.mine().cycle() / 3600 + " h";
            g.text(font, cycle, px + w - 6 - font.width(cycle), py + 14, DIM, false);
            py += 29;
        }
        g.text(font, m.x() + ", " + m.y() + ", " + m.z(), px, py + 3, TEXT, false);
        String far = Markers.distance(away(m));
        if (Surveyor.here(minecraft)) g.text(font, far, px + w - font.width(far), py + 3, GOLD, false);
        py += 15;
        boolean leads = leadsTo(m);
        button(g, px, py, half, leads ? "Cancel" : "Set waypoint", leads ? 0xFFFF9990 : TEXT, tip(leads ? "Remove this destination" : "Show the way there"), () -> {
            if (!leads) { lead(m.name(), m.x(), m.y(), m.z()); return; }
            String error = MapSupport.cancel();
            say(error.isEmpty() ? "Waypoint removed." : error);
        });
        button(g, px + half + 4, py, half, "Copy", TEXT, tip("Copy the coordinates"), () -> copy(m.x(), m.y(), m.z()));
        py += 20;
        if (m.point() != null) {
            var point = m.point();
            if (!point.death()) button(g, px, py, half, "Edit", TEXT, List.of(), () -> edit(new Form(point, point.x(), point.y(), point.z(), point.color())));
            button(g, px + (point.death() ? 0 : half + 4), py, half, "Delete", 0xFFFF9990, List.of(), () -> { delete(point); selected = null; });
            return py + 20;
        }
        var place = m.place();
        if (!place.blocks().isEmpty()) {
            py = title(g, "Ores", px, py);
            int at = px;
            for (var ore : place.blocks()) {
                int size = Math.min(w, font.width(ore) + 8);
                if (at + size > px + w && at > px) { at = px; py += 15; }
                var hit = new Hit(at, py, size, 13, tip("Click: every place with " + ore), () -> find(ore, Markers.matching(p -> p.blocks().contains(ore))), null);
                if (add(hit)) {
                    g.fill(at, py, at + size, py + 13, over(g, hit) ? 0xFF2C4048 : BOX);
                    g.text(font, cut(ore, size - 6), at + 4, py + 3, TEXT, false);
                }
                at += size + 3;
            }
            py += 16;
        }
        if (!place.mobs().isEmpty()) {
            py = title(g, "Mobs", px, py);
            for (var mob : place.mobs()) {
                var hit = new Hit(px - 3, py, w + 6, 13, tip("Click: wiki page", "Right-click: everywhere it lives"), () -> ItemWiki.openNamed(mob.name()), () -> find(mob.name(), Markers.withMob(mob.name())));
                if (add(hit) && over(g, hit)) g.fill(px - 3, py, px + w + 3, py + 13, 0x30FFFFFF);
                String level = mob.level() > 0 ? "Lv " + mob.level() : "";
                g.text(font, cut((mob.count() > 1 ? mob.count() + "× " : "") + mob.name(), w - 6 - font.width(level)), px, py + 3, TEXT, false);
                g.text(font, level, px + w - font.width(level), py + 3, DIM, false);
                py += 13;
            }
        }
        if (!place.drops().isEmpty()) {
            py = title(g, "Drops (" + place.drops().size() + ")", px, py);
            int columns = w / 18, i = 0;
            for (var drop : place.drops()) {
                int ix = px + i % columns * 18, iy = py + i / columns * 18;
                i++;
                String id = ItemBook.idOf(drop.item());
                int color = ItemBook.rarityColor(drop.rarity());
                var hit = new Hit(ix, iy, 18, 18, List.of(Component.literal(drop.item()).withColor(color), Component.literal(ItemBook.rarityName(drop.rarity()) + " drop").withColor(0x9DB0B5),
                        Component.literal("Click: wiki page · Right-click: every place").withColor(0x7F9399)), () -> ItemWiki.openNamed(drop.item()), () -> find(drop.item(), Markers.dropping(drop.item())));
                if (!add(hit)) continue;
                g.fill(ix, iy, ix + 17, iy + 17, over(g, hit) ? 0xFF2C4048 : BOX);
                g.fill(ix, iy + 16, ix + 17, iy + 17, color);
                if (id != null) ItemBook.icon(g, id, ix, iy);
                else g.centeredText(font, drop.item().substring(0, 1), ix + 8, iy + 4, color);
            }
            py += Math.ceilDiv(place.drops().size(), columns) * 18;
        }
        var stock = m.layer().equals("npc") ? ItemBook.stock(m.name()) : List.<ItemBook.Ware>of();
        if (!stock.isEmpty()) {
            py = title(g, "Sells (" + stock.size() + ")", px, py);
            for (var ware : stock) {
                String label = ItemBook.name(ware.id());
                var hit = new Hit(px - 3, py, w + 6, 24, tip("Click: wiki page"), () -> ItemWiki.openNamed(label), null);
                if (add(hit)) {
                    if (over(g, hit)) g.fill(px - 3, py, px + w + 3, py + 24, 0x30FFFFFF);
                    ItemBook.icon(g, ware.id(), px, py + 4);
                    g.text(font, cut(label, w - 22), px + 20, py + 3, TEXT, false);
                    g.text(font, cut(ware.price(), w - 22), px + 20, py + 13, GOLD, false);
                }
                py += 24;
            }
        }
        if (!place.flights().isEmpty()) {
            py = title(g, "Flies to (blue lines)", px, py);
            for (var id : place.flights()) {
                var to = Markers.PLACES.stream().filter(o -> o.place().id().equals(id)).findFirst().orElse(null);
                if (to != null) py = row(g, px, py, w, to, null, to.name(), to.type(), Markers.distance(Math.hypot(to.x() - m.x(), to.z() - m.z())), () -> select(to, true));
            }
        }
        return py + 2;
    }

    private void form(GuiGraphicsExtractor g) {
        int rows = Math.ceilDiv(Markers.CHOICES.size(), 10), icons = BELOW + 88, foot = icons + rows * 17 + 5;
        panel(g, LEFT, BELOW, COLUMN, foot + 21 - BELOW);
        int px = LEFT + 8, w = COLUMN - 16, half = (w - 4) / 2;
        g.text(font, form.old == null ? "New waypoint" : "Edit waypoint", px, BELOW + 8, 0xFFF4FAF8, true);
        for (int i = 0; i < 3; i++) g.text(font, AXES[i], px + i * 58, BELOW + 49, DIM, false);
        for (int i = 0; i < SWATCHES.length; i++) {
            int color = SWATCHES[i], sx = px + i * 17, sy = BELOW + 67;
            hits.add(new Hit(sx, sy, 15, 15, List.of(), () -> form.color = color, null));
            g.fill(sx, sy, sx + 15, sy + 15, form.color == color ? 0xFFFFFFFF : LINE);
            g.fill(sx + 2, sy + 2, sx + 13, sy + 13, 0xFF000000 | color);
        }
        double gui = gui();
        int size = 16 * Math.max(1, (int) (13 * gui / 16));
        for (int i = 0; i < Markers.CHOICES.size(); i++) {
            var choice = Markers.CHOICES.get(i);
            int sx = px + i % 10 * 17, sy = icons + i / 10 * 17;
            boolean chosen = form.icon.equals(choice.id());
            var hit = new Hit(sx, sy, 16, 16, tip(choice.label(), choice.shape() ? "Takes the color you choose" : "Keeps its own colors"), () -> form.icon = choice.id(), null);
            hits.add(hit);
            if (chosen || over(g, hit)) g.fill(sx, sy, sx + 16, sy + 16, chosen ? 0xFFFFFFFF : LINE);
            g.fill(sx + 1, sy + 1, sx + 15, sy + 15, chosen ? 0xFF2C4048 : BOX);
            Markers.pixels(g, gui, () -> Markers.icon(g, choice.icon(), choice.shape() ? 0xFF000000 | form.color : -1, (int) Math.round((sx + 8) * gui), (int) Math.round((sy + 8) * gui), size));
        }
        button(g, px, foot, half, "Save", OPEN, List.of(), this::saveForm);
        button(g, px + half + 4, foot, half, "Cancel", TEXT, List.of(), () -> select(null, false));
    }

    private void layers(GuiGraphicsExtractor g) {
        int px = width - LAYERS - 6, count = Places.LAYERS.size() + 1;
        boolean open = MapBook.data.layersOpen;
        panel(g, px, 6, LAYERS, open ? 42 + count * LAYER_ROW : 18);
        var fold = new Hit(px, 6, LAYERS, 17, List.of(), () -> { MapBook.data.layersOpen = !open; MapBook.save(); }, null);
        hits.add(fold);
        g.text(font, "Map Layers", px + 6, 12, 0xFFF4FAF8, true);
        g.text(font, open ? "-" : "+", px + LAYERS - 12, 12, over(g, fold) ? EDGE : DIM, false);
        if (!open) return;
        int py = 24;
        var names = new LinkedHashMap<String, String>();
        for (var layer : Places.LAYERS) names.put(layer, Places.GROUPS.get(layer));
        names.put(MapBook.OWN, "My waypoints");
        double gui = gui();
        for (var e : names.entrySet()) {
            String layer = e.getKey();
            boolean on = MapBook.shown(layer), own = layer.equals(MapBook.OWN);
            var hit = new Hit(px + 2, py, LAYERS - 4, LAYER_ROW, tip(on ? "Click to hide" : "Click to show", "Right-click: only this one"), () -> MapBook.show(layer, !on), () -> only(layer));
            hits.add(hit);
            if (over(g, hit)) g.fill(px + 2, py, px + LAYERS - 2, py + LAYER_ROW, 0x30FFFFFF);
            int size = 16 * Math.max(1, (int) (13 * gui / 16)), cy = (int) Math.round((py + LAYER_ROW / 2.0) * gui), tint = own ? 0xFF66CABB : -1;
            Markers.pixels(g, gui, () -> Markers.icon(g, Markers.layerIcon(layer), on ? tint : 0x60FFFFFF & tint, (int) Math.round((px + 12) * gui), cy, size));
            String many = "" + (own ? MapBook.data.points.size() : Markers.PLACES.stream().filter(m -> m.layer().equals(layer)).count());
            g.text(font, cut(e.getValue(), LAYERS - 52), px + 22, py + 3, on ? TEXT : 0xFF6F8087, false);
            g.text(font, many, px + LAYERS - 19 - font.width(many), py + 3, DIM, false);
            int bx = px + LAYERS - 14, by = py + 2;
            g.fill(bx, by, bx + 9, by + 9, on ? EDGE : LINE);
            g.fill(bx + 1, by + 1, bx + 8, by + 8, on ? 0xFF2C4048 : BOX);
            if (on) g.fill(bx + 3, by + 3, bx + 6, by + 6, OPEN);
            py += LAYER_ROW;
        }
        py += 3;
        int half = (LAYERS - 14) / 2;
        boolean any = names.keySet().stream().anyMatch(MapBook::shown);
        button(g, px + 5, py, half, any ? "Hide all" : "Show all", TEXT, List.of(), () -> {
            if (any) MapBook.data.hidden.addAll(names.keySet()); else MapBook.data.hidden.clear();
            MapBook.save();
        });
        button(g, px + 9 + half, py, half, "My crafts", GOLD, tip("Places for your pinned crafts", "Camps that drop and merchants that sell what is missing"), () -> find(CRAFTS, Markers.forCrafts()));
    }
    private static void only(String layer) {
        MapBook.data.hidden.addAll(Places.LAYERS);
        MapBook.data.hidden.add(MapBook.OWN);
        MapBook.data.hidden.remove(layer);
        MapBook.save();
    }

    private void buttons(GuiGraphicsExtractor g) {
        int px = width - 6 - 6 * 20 + 2, py = height - 24;
        g.fill(px - 3, py - 3, px + 6 * 20 + 1, py + 19, BACK);
        hits.add(new Hit(px - 3, py - 3, 6 * 20 + 4, 22, List.of(), null, null));
        button(g, px, py, 18, "", TEXT, tilted() ? tip("North", "Click to look to the north, and again for the usual angle.", "Drag with the right mouse button to turn and tilt the map.") : tip("North", "Click to turn back to the north. Drag with the right mouse button to turn the map."), this::north);
        // The needle always points to the north.
        double turn = Math.atan2(Math.sin(yaw), Math.cos(yaw) * Math.sin(tilt));
        g.pose().pushMatrix();
        g.pose().translate(px + 9, py + 8);
        g.pose().rotate((float) turn);
        g.fill(-1, -6, 1, 0, 0xFFE86450);
        g.fill(-1, 0, 1, 6, 0xFFE9F1F4);
        g.pose().popMatrix();
        button(g, px + 20, py, 18, "+", TEXT, tip("Zoom in"), () -> zoom(1.5, wide() / 2.0, tall() / 2.0));
        button(g, px + 40, py, 18, "-", TEXT, tip("Zoom out"), () -> zoom(1 / 1.5, wide() / 2.0, tall() / 2.0));
        button(g, px + 60, py, 18, tilted() ? "2D" : "3D", GOLD, tip(tilted() ? "Look straight down" : "Look from the side", "Key: V"), () -> tilt(!tilted()));
        button(g, px + 80, py, 18, "◎", TEXT, tip("Center on me", "Key: Space"), this::home);
        button(g, px + 100, py, 18, "⚙", TEXT, tip("Map settings"), () -> minecraft.gui.setScreen(UtilitySettingsScreen.map()));
    }
    private void bottom(GuiGraphicsExtractor g, int mx, int my) {
        String text;
        if (System.currentTimeMillis() < messageUntil) text = message;
        else {
            if (at(mx, my) != null) return;
            var land = ground(mx * gui(), my * gui());
            boolean known = Surveyor.land().height(land[0], land[2]) != Terrain.NONE;
            text = land[0] + (known ? ", " + land[1] : "") + ", " + land[2];
        }
        int w = font.width(text), px = Math.max(Math.max(LEFT + (finding != null || form != null ? COLUMN + 10 : 4), Math.max(list.left, info.left) < 0 ? 0 : Math.max(list.left, info.left) + COLUMN + 10), (width - w) / 2);
        // Above the buttons at the right when it would reach them.
        int py = px + w + 5 > width - 128 ? height - 40 : height - 20;
        g.fill(px - 5, py, px + w + 5, py + 14, BACK);
        g.text(font, text, px, py + 3, System.currentTimeMillis() < messageUntil ? GOLD : TEXT, false);
    }

    private void menu(GuiGraphicsExtractor g) {
        int w = 128, h = 60, px = Math.min(menu[0], width - w - 4), py = Math.min(menu[1], height - h - 4), bx = menu[2], by = menu[3], bz = menu[4];
        panel(g, px, py, w, h);
        g.text(font, bx + ", " + by + ", " + bz, px + 6, py + 6, DIM, false);
        String[] labels = {"Set waypoint here", "Save a waypoint…", "Copy coordinates"};
        Runnable[] actions = {() -> lead("Map point", bx, by, bz), () -> edit(new Form(null, bx, by, bz, SWATCHES[4])), () -> copy(bx, by, bz)};
        for (int i = 0; i < 3; i++) {
            var action = actions[i];
            var hit = new Hit(px + 2, py + 18 + i * 13, w - 4, 13, List.of(), () -> { menu = null; action.run(); }, null);
            hits.add(hit);
            if (hit.contains(g.mouseX(), g.mouseY())) g.fill(hit.x, hit.y, hit.x + hit.w, hit.y + hit.h, 0x30FFFFFF);
            g.text(font, labels[i], px + 6, py + 21 + i * 13, TEXT, false);
        }
    }

    /** What the mouse is on, in a few lines. */
    private void card(GuiGraphicsExtractor g, Marker m, int mx, int my) {
        record Part(String text, int color) {}
        var lines = new ArrayList<Part>();
        lines.add(new Part(m.name(), 0xFFF4FAF8));
        lines.add(new Part(m.type().toUpperCase(Locale.ROOT), m.color()));
        if (m.mine() != null) {
            var state = m.mine().at(System.currentTimeMillis() / 1000);
            lines.add(new Part((state.open() ? "Open, closes in " : "Opens in ") + clock(state.remaining()), state.open() ? OPEN : GOLD));
        }
        if (m.place() != null) {
            int shown = 0;
            for (var mob : m.place().mobs()) {
                if (++shown > 4) { lines.add(new Part("and " + (m.place().mobs().size() - 4) + " more", DIM)); break; }
                lines.add(new Part((mob.count() > 1 ? mob.count() + "× " : "") + mob.name() + (mob.level() > 0 ? " · Lv " + mob.level() : ""), TEXT));
            }
            if (!m.place().blocks().isEmpty()) lines.add(new Part(cut(String.join(", ", m.place().blocks()), 190), TEXT));
            if (!m.place().drops().isEmpty()) lines.add(new Part(m.place().drops().size() + " different drops", DIM));
            if (!m.place().flights().isEmpty()) lines.add(new Part("Flies to " + m.place().flights().size() + " places", DIM));
        }
        lines.add(new Part(m.x() + ", " + m.y() + ", " + m.z() + (Surveyor.here(minecraft) ? " · " + Markers.distance(away(m)) : ""), DIM));
        lines.add(new Part("Click for details", 0xFF7F9399));
        int w = 0;
        for (var line : lines) w = Math.max(w, font.width(line.text));
        w += 34;
        boolean beside = my - 8 < 50 + (Places.LAYERS.size() + 1) * LAYER_ROW && MapBook.data.layersOpen && width >= LEFT + COLUMN + LAYERS + 24;
        int h = lines.size() * 11 + 10, px = mx + 12 + w > (beside ? width - LAYERS - 8 : width) ? mx - 12 - w : mx + 12, py = Math.clamp(my - 8, 4, Math.max(4, height - h - 4));
        g.fill(px - 1, py - 1, px + w + 1, py + h + 1, 0xFF0D1418);
        g.fill(px, py, px + w, py + h, BACK);
        g.fill(px, py, px + 2, py + h, m.color());
        iconAt(g, m, px + 15, py + 15, gui(), 18);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i).text, px + 28, py + 6 + i * 11, lines.get(i).color, i == 0);
    }
}
