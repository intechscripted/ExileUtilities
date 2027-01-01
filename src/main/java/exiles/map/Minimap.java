package exiles.map;

import exiles.items.HudMenu;
import exiles.paths.MapLine;
import exiles.pins.DestinationGuide;
import exiles.pins.MapSupport;
import exiles.timers.MoveHudScreen;
import exiles.timers.PanelSize;
import exiles.timers.Settings;
import exiles.timers.TimerHud;
import exiles.timers.TimerPlace;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The map in a corner of the screen. */
public final class Minimap {
    static final double[] ZOOMS = {0.5, 0.75, 1, 1.5, 2, 3, 4, 6};
    /** Room around the visible part, in pixels, so that walking only moves the picture. */
    private static final int SIDE = 112, PAD = 40, TEXT = 17;
    private static final int EDGE = 0xFF0D1418, RIM = 0xFF43565F, SHINE = 0xFF66CABB, FOG = 0xFF1C2B34;
    private static final Canvas canvas = new Canvas();

    /** Changes the minimap while a menu is open. */
    public static final HudMenu.Piece PIECE = new HudMenu.Piece() {
        protected TimerHud.Panel panel(Minecraft mc, int width, int height) { return Minimap.panel(MapBook.place(), MapBook.data.size, width, height); }
        protected void draw(GuiGraphicsExtractor g, Minecraft mc, TimerHud.Panel at) { Minimap.draw(g, mc, at); }
        protected TimerPlace place() { return MapBook.place(); }
        protected int size() { return MapBook.data.size; }
        protected String corner() { return Minimap.corner(place()); }
        protected void adjust(TimerPlace place, int size) { Minimap.adjust(place, size); }
        protected void store() throws IOException { MapBook.saveChanges(); }
    };

    private Minimap() {}

    public static boolean on() { return MapSupport.own() && chosen(); }
    /** The switch in the settings, whichever map is in use. */
    public static boolean chosen() { return MapBook.data.minimap; }
    public static void toggle() {
        MapBook.data.minimap = !MapBook.data.minimap;
        MapBook.save();
    }
    /** What the player can choose about the minimap's looks. */
    public enum Choice {
        SHAPE("Shape", "Round", "Square"), VIEW("View", "3D", "2D"), TURN("Turns with you", "On", "Off"), COORDINATES("Coordinates", "On", "Off"), PINS("Places", "On", "Off"), CAVES("Cave view", "On", "Off"), YOU("You are", "Your head", "An arrow"), LEAVES("Near leaves", "See-through", "Solid"), QUALITY("3D quality", "High", "Low");
        public final String label;
        private final String yes, no;
        Choice(String label, String yes, String no) { this.label = label; this.yes = yes; this.no = no; }
        public boolean on() {
            var d = MapBook.data;
            return switch (this) { case SHAPE -> d.round; case VIEW -> d.tilted; case TURN -> d.turning; case COORDINATES -> d.coordinates; case PINS -> d.pins; case CAVES -> Settings.active.enabled(Settings.Feature.MAP_CAVES); case YOU -> d.head; case LEAVES -> d.clearLeaves; case QUALITY -> !d.simple; };
        }
        public String value() { return on() ? yes : no; }
        public void toggle() throws IOException {
            var d = MapBook.data;
            switch (this) {
                case SHAPE -> d.round = !d.round;
                case VIEW -> d.tilted = !d.tilted;
                case TURN -> d.turning = !d.turning;
                case COORDINATES -> d.coordinates = !d.coordinates;
                case PINS -> d.pins = !d.pins;
                case YOU -> d.head = !d.head;
                case LEAVES -> d.clearLeaves = !d.clearLeaves;
                case QUALITY -> d.simple = !d.simple;
                case CAVES -> { Settings.active.toggle(Settings.Feature.MAP_CAVES).save(); return; }
            }
            MapBook.save();
        }
    }
    private static boolean visible(Minecraft mc) { return on() && Surveyor.here(mc) && !mc.debugEntries.isOverlayVisible(); }

    public static TimerPlace place() { return MapBook.place(); }
    public static int size() { return MapBook.data.size; }
    public static void adjust(TimerPlace place, int size) {
        if (size == MapBook.data.size && java.util.Objects.equals(place, MapBook.place())) return;
        MapBook.place(place);
        MapBook.data.size = PanelSize.of(size);
        MapBook.changed();
    }
    public static void store() { MapBook.saveChanges(); }
    public static String corner(TimerPlace place) { return place != null ? place.corner() : "top-left"; }
    public static TimerHud.Panel panel(TimerPlace place, int chosen, int screenWidth, int screenHeight) {
        int fullHeight = SIDE + (MapBook.data.coordinates ? TEXT : 0), size = PanelSize.fit(chosen, SIDE, fullHeight, screenWidth, screenHeight);
        int width = PanelSize.scaled(SIDE, size), height = PanelSize.scaled(fullHeight, size);
        return place == null ? new TimerHud.Panel(6, 6, SIDE, fullHeight, size) : new TimerHud.Panel(place.left(width, screenWidth), place.top(height, screenHeight), SIDE, fullHeight, size);
    }
    /** What it covers right now, or null. */
    public static TimerHud.Panel covers(int screenWidth, int screenHeight) {
        return visible(Minecraft.getInstance()) ? panel(MapBook.place(), MapBook.data.size, screenWidth, screenHeight) : null;
    }

    static void zoom(int by) {
        int at = 0;
        for (int i = 0; i < ZOOMS.length; i++) if (Math.abs(ZOOMS[i] - MapBook.data.zoom) < Math.abs(ZOOMS[at] - MapBook.data.zoom)) at = i;
        MapBook.data.zoom = ZOOMS[Math.clamp(at + by, 0, ZOOMS.length - 1)];
        MapBook.save();
    }

    public static void draw(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        if (!visible(mc) || mc.gui.screen() instanceof MoveHudScreen || mc.gui.screen() instanceof MapScreen) return;
        if (PIECE.offer(mc)) return;
        draw(g, mc, panel(MapBook.place(), MapBook.data.size, g.guiWidth(), g.guiHeight()));
    }
    /** Also on the Move screen, where the world may not be the main one. */
    public static void draw(GuiGraphicsExtractor g, Minecraft mc, TimerHud.Panel at) {
        double gui = mc.getWindow().getGuiScale();
        int side = (int) Math.round(SIDE * at.size() / 100.0 * gui);
        Markers.pixels(g, gui, () -> map(g, mc, (int) Math.round(at.left() * gui), (int) Math.round(at.top() * gui), side, gui));
        if (!MapBook.data.coordinates || mc.player == null) return;
        at.draw(g, () -> {
            String text = mc.player.getBlockX() + ", " + mc.player.getBlockY() + ", " + mc.player.getBlockZ();
            int width = mc.font.width(text), x = (SIDE - width) / 2;
            g.fill(x - 4, SIDE + 6, x + width + 4, SIDE + TEXT, 0xB010151A);
            g.text(mc.font, text, x, SIDE + 8, 0xFFE8F0F0, true);
        });
    }

    private static void map(GuiGraphicsExtractor g, Minecraft mc, int left, int top, int side, double gui) {
        var data = MapBook.data;
        boolean round = data.round, live = Surveyor.here(mc);
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        var feet = live ? Surveyor.standing(mc, partial) : new net.minecraft.world.phys.Vec3(40, 116, 255);
        float look = live ? mc.player.getViewYRot(partial) : 180;
        double scale = data.zoom * gui * side / (SIDE * gui);
        Terrain cave = live ? Surveyor.cave() : null, terrain = cave != null ? cave : Surveyor.land();
        // Under a roof, a view from above shows the way.
        boolean deep = data.tilted && cave == null;
        boolean turns = data.turning && !deep;
        double yaw = deep ? View.ASIDE : turns ? Math.PI - Math.toRadians(look) : 0;
        // From the side, one thread draws it from time to time while the player walks.
        if (deep) canvas.follow(terrain, new View(feet.x, feet.z, scale, yaw, View.TILTED, feet.y, side, side), false, PAD, 1);
        else {
            // The picture always has the north at the top, and the graphics card turns it. Painting a new one for every angle would make its edges flicker.
            // For that it has finer pixels, and a square one reaches into the corners.
            int fine = turns && side <= 450 ? 2 : 1, room = PAD * fine, size = (turns && !round ? (int) Math.ceil(side * 1.4143) : side) * fine + 2 * room;
            var want = new View(feet.x, feet.z, scale * fine, 0, View.FLAT, Math.round(feet.y / 8) * 8, size, size);
            var before = canvas.view();
            if (before != null && before.scale() == want.scale() && before.width() == want.width() && before.sameAngle(want)
                    && Math.abs(before.left(feet.x, feet.z) - before.width() / 2.0) < room * 0.6 && Math.abs(before.top(feet.x, feet.y, feet.z) - before.height() / 2.0) < room * 0.6) want = before;
            canvas.want(terrain, want);
        }
        var shown = canvas.view();
        double middle = side / 2.0;
        int line = (int) Math.max(1, Math.round(gui * 0.75));
        if (round) slices(side, line);
        if (shown == null) {
            if (round) for (var s : slices) g.fill(left + s[0], top + s[1], left + side - s[0], top + s[2], FOG);
            else g.fill(left, top, left + side, top + side, FOG);
        } else if (turns && shown.yaw() == 0 && shown.tilt() == View.FLAT) {
            double homeX = shown.left(feet.x, feet.z), homeY = shown.top(feet.x, feet.y, feet.z), step = shown.scale() / scale;
            if (round) for (var s : slices) canvas.spin(g, left + s[0], top + s[1], left + side - s[0], top + s[2], left + middle, top + middle, homeX, homeY, step, yaw);
            else canvas.spin(g, left, top, left + side, top + side, left + middle, top + middle, homeX, homeY, step, yaw);
            // Everything on it follows the player in the same frame.
            shown = new View(feet.x, feet.z, scale, yaw, View.FLAT, feet.y, side, side);
            pins(g, mc, shown, feet, left + middle, top + middle, 1, middle, round, gui);
        } else {
            double ratio = scale / shown.scale(), fromX = Math.round(shown.left(feet.x, feet.z) - middle / ratio), fromY = Math.round(shown.top(feet.x, feet.y, feet.z) - middle / ratio);
            if (round) for (var s : slices) canvas.draw(g, left + s[0], top + s[1], left + side - s[0], top + s[2], fromX + s[0] / ratio, fromY + s[1] / ratio, 1 / ratio);
            else canvas.draw(g, left, top, left + side, top + side, fromX, fromY, 1 / ratio);
            pins(g, mc, shown, feet, left + middle, top + middle, ratio, middle, round, gui);
        }
        if (round) ring.draw(g, left - 2 * line, top - 2 * line, left + side + 2 * line, top + side + 2 * line, 0, 0, side + 4 * line, side + 4 * line);
        else frame(g, left, top, side, line);
        if (shown != null) {
            Markers.you(g, mc.player, left + middle, top + middle, 16 * (int) Math.max(1, Math.round(gui * 0.4)), 8 * (int) Math.max(1, Math.round(gui)), Markers.facing(shown, look));
            letters(g, mc, shown, left + middle, top + middle, middle, round, gui);
        }
    }

    private static void pins(GuiGraphicsExtractor g, Minecraft mc, View view, net.minecraft.world.phys.Vec3 feet, double cx, double cy, double ratio, double middle, boolean round, double gui) {
        double homeX = view.left(feet.x, feet.z), homeY = view.top(feet.x, feet.y, feet.z);
        MapLine.Placer placer = (x, y, z) -> new double[]{cx + (view.left(x, z) - homeX) * ratio, cy + (view.top(x, y, z) - homeY) * ratio};
        double width = Math.max(1.5, gui * 1.1);
        var brush = Markers.brush(g);
        MapLine.draw(placer, new MapLine.Frame(cx - middle, cy - middle, cx + middle, cy + middle), width, !round ? brush : (x1, y1, x2, y2, wide, color) -> {
            var part = inCircle(x1 - cx, y1 - cy, x2 - cx, y2 - cy, middle);
            if (part != null) brush.line(cx + part[0], cy + part[1], cx + part[2], cy + part[3], wide, color);
        }, new double[]{cx, cy});
        int small = 16 * (int) Math.max(1, Math.round(gui * 0.5));
        double room = middle - small / 2.0;
        if (MapBook.data.pins) for (var pin : Markers.shown()) {
            // Most places are far away.
            if (Math.abs(pin.x() - feet.x) * ratio * view.scale() > middle * 2 || Math.abs(pin.z() - feet.z) * ratio * view.scale() > middle * 2) continue;
            var at = placer.at(pin.x() + 0.5, pin.y(), pin.z() + 0.5);
            double dx = at[0] - cx, dy = at[1] - cy;
            if (round ? dx * dx + dy * dy <= room * room : Math.abs(dx) <= room && Math.abs(dy) <= room) Markers.icon(g, pin.icon(), pin.tint(), (int) Math.round(at[0]), (int) Math.round(at[1]), small);
        }
        var target = DestinationGuide.current();
        if (target == null) return;
        var at = placer.at(target.x() + 0.5, target.y(), target.z() + 0.5);
        double dx = at[0] - cx, dy = at[1] - cy, over = round ? Math.hypot(dx, dy) / room : Math.max(Math.abs(dx), Math.abs(dy)) / room;
        // Too far away, it waits at the edge.
        if (over > 1) { dx /= over; dy /= over; }
        Markers.icon(g, Markers.FLAG, target.color(), (int) Math.round(cx + dx), (int) Math.round(cy + dy), small);
    }

    /** A circle as a few wide parts. The ring covers their corners. Drawing it row by row would slow the game down. */
    private static List<int[]> slices = List.of();
    private static final Picture ring = new Picture();
    private static int ringSide, ringLine;
    private static void slices(int side, int line) {
        if (side == ringSide && line == ringLine && ring.ready()) return;
        ringSide = side;
        ringLine = line;
        double r = side / 2.0, inner = r - line + 0.5, outer = r + 2 * line - 1;
        var next = new ArrayList<int[]>();
        for (double from = 0; from < inner; ) {
            double to = Math.min(inner, Math.floor(Math.sqrt(from * from + outer * outer - inner * inner)));
            int in = (int) Math.round(r - Math.sqrt(inner * inner - from * from)), a = (int) Math.round(r + from), b = (int) Math.round(r + to);
            next.add(new int[]{in, a, b});
            next.add(new int[]{in, side - b, side - a});
            from = to;
        }
        slices = List.copyOf(next);
        int size = side + 4 * line;
        var pixels = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double dx = x + 0.5 - size / 2.0, dy = y + 0.5 - size / 2.0, far = Math.hypot(dx, dy);
            int color = far >= r + 2 * line || far < r - line ? 0 : far >= r + line || far < r ? EDGE
                    : Math.min(Math.abs(dx), Math.abs(dy)) < Math.max(Math.abs(dx), Math.abs(dy)) * 0.18 ? SHINE : RIM;
            pixels.putInt(color & 0xFF00FF00 | color >> 16 & 255 | (color & 255) << 16);
        }
        ring.put(pixels.flip(), size, size);
    }

    private static void frame(GuiGraphicsExtractor g, int left, int top, int side, int line) {
        int right = left + side, bottom = top + side;
        int[] colors = {EDGE, RIM, EDGE};
        for (int i = 0; i < 3; i++) {
            int from = (i - 1) * line, to = i * line;
            g.fill(left - to, top - to, right + to, top - from, colors[i]);
            g.fill(left - to, bottom + from, right + to, bottom + to, colors[i]);
            g.fill(left - to, top - from, left - from, bottom + from, colors[i]);
            g.fill(right + from, top - from, right + to, bottom + from, colors[i]);
        }
        // Bright corners, like the frame of a window.
        int arm = side / 12;
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? left - line : right, y = i < 2 ? top - line : bottom;
            int ax = (i & 1) == 0 ? x : right + line - arm, ay = i < 2 ? y : bottom + line - arm;
            g.fill(ax, y, ax + arm, y + line, SHINE);
            g.fill(x, ay, x + line, ay + arm, SHINE);
        }
    }

    private static void letters(GuiGraphicsExtractor g, Minecraft mc, View view, double cx, double cy, double middle, boolean round, double gui) {
        float size = (float) Math.max(1, Math.round(gui * 0.75));
        double cos = Math.cos(view.yaw()), sin = Math.sin(view.yaw()), flat = Math.sin(view.tilt());
        for (int i = 0; i < 4; i++) {
            int wx = i == 1 ? 1 : i == 3 ? -1 : 0, wz = i == 0 ? -1 : i == 2 ? 1 : 0;
            double dx = wx * cos - wz * sin, dy = (wx * sin + wz * cos) * flat, by = round ? Math.hypot(dx, dy) : Math.max(Math.abs(dx), Math.abs(dy));
            String letter = "NESW".substring(i, i + 1);
            int width = mc.font.width(letter);
            g.pose().pushMatrix();
            g.pose().translate((float) Math.round(cx + dx / by * middle), (float) Math.round(cy + dy / by * middle));
            g.pose().scale(size, size);
            g.fill(-4, -5, 5, 5, 0xE00D1418);
            g.text(mc.font, letter, -width / 2, -4, i == 0 ? 0xFFFFD27C : 0xFFC9D5DA, false);
            g.pose().popMatrix();
        }
    }

    /** The part of a line inside of a circle around 0, 0, or null. */
    static double[] inCircle(double x1, double y1, double x2, double y2, double radius) {
        double dx = x2 - x1, dy = y2 - y1, a = dx * dx + dy * dy, b = x1 * dx + y1 * dy, c = x1 * x1 + y1 * y1 - radius * radius;
        if (a < 1e-9) return c <= 0 ? new double[]{x1, y1, x2, y2} : null;
        double root = b * b - a * c;
        if (root <= 0) return null;
        double from = Math.max(0, (-b - Math.sqrt(root)) / a), to = Math.min(1, (-b + Math.sqrt(root)) / a);
        return from >= to ? null : new double[]{x1 + dx * from, y1 + dy * from, x1 + dx * to, y1 + dy * to};
    }
}
