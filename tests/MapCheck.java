package exiles.map;

import exiles.pins.Places;
import exiles.timers.Schedule;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The flat and tilted views, what hides what, and the finished world inside the mod. */
public final class MapCheck {
    public static void main(String[] args) throws Exception {
        view();
        alarm();
        painting();
        var land = new Terrain(true);
        land.open();
        flat(land);
        sides(land);
        System.out.println("Map checks passed");
    }

    private static void view() {
        for (double yaw : new double[]{0, -Math.PI / 4, 1.1}) for (double tilt : new double[]{View.FLAT, View.TILTED}) {
            var view = new View(120, -300, 1.7, yaw, tilt, 90, 800, 600);
            near(view.left(120, -300), 400);
            near(view.top(120, 90, -300), 300);
            var back = view.ground(view.left(50, 77), view.top(50, 130, 77), 130);
            near(back[0], 50);
            near(back[1], 77);
            var zoomed = view.zoomed(4, 100, 500);
            var a = view.ground(100, 500, 90);
            near(zoomed.left(a[0], a[1]), 100);
            near(zoomed.top(a[0], 90, a[1]), 500);
        }
        var north = new View(0, 0, 1, 0, View.FLAT, 90, 100, 100);
        expect(north.left(10, 0) > 50 && north.top(0, 90, -10) < 50, "North is up and east is right");
        near(MapScreen.keep(-1800, -1800, 1400, 200), -1800);
        near(MapScreen.keep(-5000, -1800, 1400, 200), -1800);
        // However much is in view, the map can always be moved.
        near(MapScreen.keep(-1800, -1800, 1400, 1600), -840);
        near(MapScreen.keep(1400, -1800, 1400, 9000), 440);
        double middleX = (World.WEST + World.EAST) / 2.0, middleZ = (World.NORTH + World.SOUTH) / 2.0;
        for (double yaw = -3; yaw < 3.2; yaw += 0.37) for (double tilt : new double[]{View.LOWEST, View.TILTED, 1, View.STEEPEST, View.FLAT}) for (double scale : new double[]{0.5, 0.8, 1.5, 4, 20}) for (int side = 0; side < 4; side++) {
            var view = new View(middleX, middleZ, scale, yaw, tilt, 90, 1920, 1080);
            double across = side == 0 ? 60 : side == 1 ? -60 : 0, down = side == 2 ? 60 : side == 3 ? -60 : 0;
            var to = view.ground(960 + across, 540 + down, 90);
            var kept = MapScreen.kept(view.at(to[0], to[1]));
            expect(Math.hypot(kept[0] - to[0], kept[1] - to[1]) < 1e-6, "The map can be dragged at yaw " + yaw + ", tilt " + tilt + ", scale " + scale);
            for (int i = 0; i < 400; i++) { to = view.at(kept[0], kept[1]).ground(960 + across * 5, 540 + down * 5, 90); kept = MapScreen.kept(view.at(to[0], to[1])); }
            expect(kept[0] >= World.WEST && kept[0] <= World.EAST && kept[1] >= World.NORTH && kept[1] <= World.SOUTH, "The middle stays on the world");
        }
        var turned = new View(0, 0, 1, -Math.PI / 4, View.TILTED, 90, 100, 100);
        expect(turned.left(10, 10) > 60 && Math.abs(turned.top(10, 90, 10) - 50) < 1e-6, "The tilted view looks like the website's");
        expect(turned.top(0, 100, 0) < 50, "Higher places are higher in the picture");
    }

    private static void alarm() {
        for (var mine : Schedule.MINES) for (int minutes : new int[]{1, 25, 60}) {
            long now = 1_800_000_000L;
            while (mine.at(now).open()) now += 60;
            long opens = now + mine.at(now).remaining(), alarm = opens - minutes * 60L;
            var done = new HashMap<String, Long>();
            expect(MineAlarm.due(alarm - 1, minutes, m -> m == mine, done).isEmpty(), mine.name() + " is not due yet");
            expect(MineAlarm.due(alarm, minutes, m -> m == mine, done).equals(List.of(mine)), mine.name() + " is due " + minutes + " minutes before it opens");
            expect(MineAlarm.due(alarm, minutes, m -> m != mine, done).stream().noneMatch(m -> m == mine), "A mine that is turned off stays quiet");
            expect(MineAlarm.due(alarm, 0, m -> true, done).isEmpty(), "Off means off");
            expect(MineAlarm.due(opens, minutes, m -> m == mine, done).isEmpty(), "An open mine is not announced");
            done.put(mine.name(), opens);
            expect(MineAlarm.due(alarm + 30, minutes, m -> m == mine, done).isEmpty(), "Each opening comes up once");
            expect(MineAlarm.due(alarm + mine.cycle(), minutes, m -> m == mine, done).equals(List.of(mine)), "The next opening comes up again");
        }
        expect(MineAlarm.act(true) == MineAlarm.Act.OFFER && MineAlarm.act(false) == MineAlarm.Act.LEAD, "The player's own destination stays");
    }

    private static Terrain.Chunk chunk(int cx, int cz, int height, int rgb) {
        var chunk = new Terrain.Chunk(cx, cz);
        Arrays.fill(chunk.height(), (short) height);
        Arrays.fill(chunk.top(), Terrain.pack(rgb));
        Arrays.fill(chunk.wall(), Terrain.pack(0x808080));
        return chunk;
    }
    private static void painting() {
        var land = new Terrain(false);
        for (int cz = -4; cz < 4; cz++) for (int cx = -4; cx < 4; cx++) land.put(chunk(cx, cz, 90, 0x00C000));
        // A tower in the middle, 8 by 8 blocks and 20 high.
        var tower = chunk(0, 0, 90, 0x00C000);
        for (int z = 4; z < 12; z++) for (int x = 4; x < 12; x++) { tower.height()[z * 16 + x] = 110; tower.top()[z * 16 + x] = Terrain.pack(0xD00000); }
        land.put(tower);
        int before = land.version();
        land.merge();
        expect(land.version() >= before && land.height(8, 8) == 110 && land.height(20, 8) == 90 && land.height(500, 0) == Terrain.NONE, "Heights are kept");

        for (double yaw : new double[]{0, -Math.PI / 4, 2.2}) {
            var flat = new View(8, 8, 4, yaw, View.FLAT, 90, 160, 260);
            var picture = new int[160 * 260];
            Painter.paint(land, flat, picture);
            expect(count(picture, "red") > 900 && count(picture, "red") < 1150, "The tower covers 8 by 8 blocks from above: " + count(picture, "red"));
            expect(count(picture, "grey") == 0, "No walls from above");
            var tilted = flat.turned(yaw, View.TILTED);
            Painter.paint(land, tilted, picture);
            int left = (int) tilted.left(8, 8), top = (int) tilted.top(8, 110, 8);
            expect(kind(picture[top * 160 + left]).equals("red"), "The top of the tower is where the view puts it");
            expect(count(picture, "grey") > 1000, "The tower has walls: " + count(picture, "grey"));
            expect(kind(picture[(int) tilted.top(8, 90, 8) * 160 + left]).equals("grey"), "The wall hides the ground behind it");
        }
        // Zoomed out, the coarse levels show the same land.
        for (double scale : new double[]{0.7, 0.3}) {
            var picture = new int[200 * 200];
            Painter.paint(land, new View(0, 0, scale, 0, View.FLAT, 90, 200, 200), picture);
            int side = (int) Math.round(128 * scale);
            expect(Math.abs(count(picture, "green") + count(picture, "red") - side * side) < side * 6, "Size when zoomed out: " + count(picture, "green"));
        }
        int version = land.version();
        land.put(chunk(2, 2, 90, 0x00C000));
        land.merge();
        expect(land.version() == version, "The same chunk again changes nothing");
    }
    /** All files are whole, every place is on the map, and the heights fit together. */
    private static void flat(Terrain land) {
        for (var p : Places.ALL) {
            expect(p.x() > World.WEST && p.x() < World.EAST && p.z() > World.NORTH && p.z() < World.SOUTH, p.name() + " is inside the world");
            expect(land.height(p.x(), p.z()) != Terrain.NONE, p.name() + " is on land: " + p.x() + " " + p.z());
        }
        expect(land.height(World.WEST - 40, 0) == Terrain.NONE && land.height(0, World.SOUTH + 40) == Terrain.NONE && land.height(1e6, -1e6) == Terrain.NONE, "The world ends");
        var before = new HashMap<Long, Integer>();
        for (int z = World.NORTH; z < World.SOUTH; z += 37) for (int x = World.WEST; x < World.EAST; x += 37) before.put((long) x << 32 | z & 0xFFFFFFFFL, land.height(x, z));
        int regions = 0;
        long columns = 0;
        for (int rz = -6; rz <= 7; rz++) for (int rx = -9; rx <= 6; rx++) {
            var region = land.ready(rx, rz, true);
            if (region == null) continue;
            regions++;
            for (short h : region.levels[0].height) if (h != Terrain.NONE) {
                columns++;
                expect(h >= land.low() && h <= land.high(), "Heights are inside the range");
            }
        }
        expect(regions > 100 && columns > 5_500_000, "The world is whole: " + regions + " regions, " + columns + " columns");
        int differ = 0;
        for (var e : before.entrySet()) {
            int h = land.height((int) (e.getKey() >> 32), (int) (long) e.getKey());
            // The coarse grid shows the average of a few columns, which differs beside a cliff.
            if (h == Terrain.NONE != (e.getValue() == Terrain.NONE) || Math.abs(h - e.getValue()) > 12) differ++;
        }
        expect(differ < before.size() * 0.05, "The coarse heights are right: " + differ + " of " + before.size() + " differ");
        land.rest();
        expect(land.height(40, 255) != Terrain.NONE && land.ready(0, 0, false) != null, "Land stays when memory is let go");
        var fresh = new Terrain(true);
        fresh.open();
        fresh.exact(new View(40, 255, 3, View.ASIDE, View.TILTED, 116, 900, 600));
        for (int z = 200; z < 300; z++) for (int x = 0; x < 80; x++) expect(fresh.height(x, z) == land.ready(x >> 8, z >> 8, true).levels[0].height[(z & 255) << 8 | x & 255], "Heights in a view from the side are exact");
        var one = new int[300 * 200];
        var two = new int[300 * 200];
        var view = new View(40, 255, 1.3, 0, View.FLAT, 90, 300, 200);
        Painter.paint(land, view, one);
        land.rest();
        Painter.paint(land, view, two);
        expect(Arrays.equals(one, two), "It looks the same after it was let go");
        Painter.paint(land, new View(World.WEST - 900, 0, 1, 0, View.FLAT, 90, 300, 200), one);
        expect(Arrays.stream(one).allMatch(p -> p == World.OUTSIDE), "Nothing is painted outside");
        // Every area has its name inside its own border, and its border is where another one begins.
        for (int i = 0; i < Areas.ALL.size(); i++) {
            var area = Areas.ALL.get(i);
            expect(Areas.number(area.x(), area.z()) == i + 1, area.name() + " is where its name is: " + Areas.number(area.x(), area.z()));
            expect(Areas.border(i + 1, 8, land).length > 5 * 40, area.name() + " has a border");
        }
        expect(Areas.number(World.WEST - 40, 0) == 0 && Areas.number(0, World.SOUTH + 40) == 0 && Areas.at(1 << 20, 0) == Areas.NOWHERE, "Outside is no area");
        for (int z = World.NORTH; z < World.SOUTH - 4; z += 7) for (int x = World.WEST; x < World.EAST - 4; x += 7) {
            int a = Areas.at(x, z), b = Areas.at(x + 2, z);
            if (a != Areas.NOWHERE && b != Areas.NOWHERE) expect((a & 15) == (b & 15) ? Math.abs((a >> 4) - (b >> 4)) < 2 : a >> 4 == 0 && b >> 4 == 0, "The way to the border grows step by step at " + x + " " + z);
        }
    }
    /** All land has its blocks, they are as high as on the flat map, and pictures from any side fit together. */
    private static void sides(Terrain land) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var scene = new Scene();
        scene.busy(true);
        int columns = 0, wrong = 0;
        for (int z = World.NORTH + 5; z < World.SOUTH; z += 11) for (int x = World.WEST + 5; x < World.EAST; x += 11) {
            int h = land.ready(x >> 8, z >> 8, true) == null ? Terrain.NONE : land.ready(x >> 8, z >> 8, true).levels[0].height[(z & 255) << 8 | x & 255];
            var chunk = scene.region(x >> 8, z >> 8).chunk(x >> 4, z >> 4);
            int top = chunk == null ? -64 : chunk.top()[(z & 15) << 4 | x & 15];
            if (h == Terrain.NONE && top <= -64) continue;
            columns++;
            if (h == Terrain.NONE || top <= -64 || Math.abs(top - h) > 3) wrong++;
        }
        expect(columns > 45_000 && wrong < columns * 0.01, "The blocks are as high as the flat map: " + wrong + " of " + columns + " are not");

        for (double yaw : new double[]{View.ASIDE, 0, 2.2}) for (double tilt : new double[]{View.LOWEST, View.TILTED, View.STEEPEST}) for (double scale : new double[]{0.36, 1.7, 16}) {
            var view = new View(60.3, 300.7, scale, yaw, tilt, 90, 192, 128).aligned();
            expect(Math.abs(view.left(0, 0) - Math.rint(view.left(0, 0))) < 1e-4 && Math.abs(view.top(0, 0, 0) - Math.rint(view.top(0, 0, 0))) < 1e-4, "The pixels are always in the same places");
            expect(Math.hypot(view.x() - 60.3, view.z() - 300.7) * scale < 3, "Aligning moves the view by less than a few pixels");
            var whole = new int[192 * 128];
            tracer(scene).paint(view, 0, 0, 192, 128, whole, 0, 192);
            expect(Arrays.stream(whole).noneMatch(p -> p == 0 || (p >>> 24 & 15) == 0), "Every pixel is painted and has its area at " + scale);
            var pieces = new int[192 * 128];
            for (int y = 0; y < 128; y += 64) for (int x = 0; x < 192; x += 64) tracer(scene).paint(view, x, y, 64, 64, pieces, y * 192 + x, 192);
            expect(Arrays.equals(whole, pieces), "The pieces of a picture fit together at " + scale);
            // Moving by whole pixels shows the same picture somewhere else.
            var to = view.ground(96 + 40, 64 + 16, 90);
            var moved = new int[192 * 128];
            tracer(scene).paint(view.at(to[0], to[1]), 0, 0, 192, 128, moved, 0, 192);
            int differ = 0;
            for (int y = 0; y < 112; y++) for (int x = 0; x < 152; x++) if (moved[y * 192 + x] != whole[(y + 16) * 192 + x + 40]) differ++;
            expect(differ < 170, "Moving does not change the picture at " + scale + ": " + differ);
        }
        // Smoothing leaves even places alone and keeps the colours.
        var view = new View(60, 300, 3, View.ASIDE, View.TILTED, 90, 128, 128);
        var plain = new int[128 * 128];
        var soft = new int[128 * 128];
        tracer(scene).paint(view, 0, 0, 128, 128, plain, 0, 128);
        tracer(scene).smooth(view, 0, 0, 128, plain, soft);
        expect(!Arrays.equals(plain, soft) && apart(plain, soft) < 3, "Smooth edges have the same colours: " + apart(plain, soft));
        // Memory is let go of, and the same comes back.
        scene.busy(false);
        var again = new int[128 * 128];
        tracer(scene).paint(view, 0, 0, 128, 128, again, 0, 128);
        expect(Arrays.equals(plain, again), "It looks the same after it was let go");
        // The sea in the south is blue, the one in the north-east is lava, and there is nothing outside.
        expect(color(scene, land, 420, 1300, p -> (p >> 16 & 255) > (p & 255) + 30), "The sea is blue");
        expect(color(scene, land, 1130, -300, p -> (p & 255) > (p >> 16 & 255) + 90), "The lava is orange");
        expect(color(scene, land, World.WEST - 900, 0, p -> (p & 0xFFFFFF) == (World.OUTSIDE & 0xFFFFFF)), "Nothing is painted outside");
    }
    /** Without the game there are no textures, so each block has one colour. */
    private static final java.util.Map<Integer, Looks.Look> LOOKS = new java.util.concurrent.ConcurrentHashMap<>();
    private static Tracer tracer(Scene scene) {
        var up = Looks.side(Direction.UP, 0, 0, 0, 1, 1, 1, Looks.texture(1, 1, new int[]{0xFFB0B0B0}), Looks.WATER, 0xFFFFFF);
        return new Tracer(scene, id -> LOOKS.computeIfAbsent(id, MapCheck::look), up, () -> false);
    }
    private static Looks.Look look(int id) {
        var state = Block.stateById(id);
        if (state.isAir()) return Looks.NOTHING;
        if (state.is(Blocks.WATER)) return new Looks.Look(false, false, true, true, state.getBlock(), null, new Looks.Quad[0]);
        if (!state.is(Blocks.LAVA) && !state.isSolidRender()) return Looks.NOTHING;
        int color = state.is(Blocks.LAVA) ? 0xFFD06010 : 0xFF000000 | 0x404040 + (id * 7919 & 0x7F7F7F);
        var faces = new Looks.Quad[6][];
        for (var side : Direction.values()) faces[side.ordinal()] = new Looks.Quad[]{Looks.side(side, 0, 0, 0, 1, 1, 1, Looks.texture(1, 1, new int[]{color}), Looks.PLAIN, 0xFFFFFF)};
        return new Looks.Look(false, true, false, false, state.getBlock(), faces, null);
    }
    private static boolean color(Scene scene, Terrain land, int x, int z, java.util.function.IntPredicate right) {
        int h = land.height(x, z);
        var pixels = new int[60 * 40];
        tracer(scene).paint(new View(x, z, 2, View.ASIDE, View.TILTED, h == Terrain.NONE ? 60 : h, 60, 40), 0, 0, 60, 40, pixels, 0, 60);
        return Arrays.stream(pixels).filter(right).count() > pixels.length * 0.9;
    }
    private static double apart(int[] a, int[] b) {
        double most = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            long sum = 0;
            for (int i = 0; i < a.length; i++) sum += (a[i] >> shift & 255) - (b[i] >> shift & 255);
            most = Math.max(most, Math.abs((double) sum / a.length));
        }
        return most;
    }
    private static int count(int[] picture, String kind) { return (int) Arrays.stream(picture).filter(p -> kind(p).equals(kind)).count(); }
    private static String kind(int p) {
        int r = p & 255, g = p >> 8 & 255, b = p >> 16 & 255;
        return r > 90 && g < 30 ? "red" : r > 45 && g < 20 && b < 20 ? "dark red" : g > 90 && r < 30 ? "green" : Math.abs(r - g) < 14 && Math.abs(g - b) < 14 && r > 60 ? "grey" : "fog";
    }
    private static void near(double actual, double wanted) { if (Math.abs(actual - wanted) > 1e-6) throw new AssertionError(actual + " instead of " + wanted); }
    private static void expect(boolean right, String what) { if (!right) throw new AssertionError(what); }
}
