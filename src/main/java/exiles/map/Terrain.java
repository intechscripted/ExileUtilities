package exiles.map;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A height and two colours for each column. The world's surface is finished and comes with the mod, in one file for 16 by 16 chunks.
 * The land under a roof is read while the player walks: the game's thread only hands over new chunks, and everything else happens on the map's own thread.
 */
final class Terrain {
    static final short NONE = Short.MIN_VALUE;
    static final int SIDE = 256, LEVELS = 3;
    private static final int KEEP = 72, FEW = 9;
    /** One coarse grid of heights for the whole world: its corner, its size and the blocks in each cell. */
    private static final int GRID_WEST = -2048, GRID_NORTH = -1280, WIDE = 896, TALL = 768, CELL = 4;

    /** One chunk, rows of x. Colours are 5, 6 and 5 bits of red, green and blue. */
    record Chunk(int cx, int cz, short[] height, short[] top, short[] wall) {
        Chunk(int cx, int cz) {
            this(cx, cz, new short[256], new short[256], new short[256]);
            Arrays.fill(height, NONE);
        }
    }
    /** A region at 1, 2 or 4 blocks for each cell. The top already includes the light. */
    static final class Level {
        final int bits;
        final short[] height, top, wall;
        Level(int bits) {
            this.bits = bits;
            height = new short[1 << 2 * bits];
            top = new short[1 << 2 * bits];
            wall = new short[1 << 2 * bits];
            Arrays.fill(height, NONE);
        }
    }
    static final class Region {
        final int x, z;
        /** The finest level is let go when the memory is needed for other places. */
        final Level[] levels = {null, new Level(7), new Level(6)};
        /** The colours of the finest level before the light. Null for finished land. */
        private short[] plain;
        final BitSet known = new BitSet(256), stale = new BitSet(256);
        private boolean read;
        private long used;
        Region(int x, int z) { this.x = x; this.z = z; }
    }

    private final boolean finished;
    private volatile short[] grid;
    private final ConcurrentHashMap<Long, Region> regions = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Chunk> arrived = new ConcurrentLinkedQueue<>();
    private long clock;
    /** Goes up whenever a picture that is already painted may be out of date. */
    private volatile int version;
    private volatile int low = 0, high = 1;

    /** With true, the world that comes with the mod. Otherwise empty, and chunks can be put in. */
    Terrain(boolean finished) { this.finished = finished; }
    /** Reads the heights of the whole world. Call it once, in the background. */
    void open() {
        try (var in = World.unpack("flat/heights")) {
            if (in == null) throw new IOException("The map is missing");
            low = in.readShort();
            high = in.readShort();
            var heights = new short[WIDE * TALL];
            ByteBuffer.wrap(in.readNBytes(heights.length * 2)).asShortBuffer().get(heights);
            grid = heights;
        } catch (IOException | java.nio.BufferUnderflowException e) { World.log("Could not read the heights of the world", new IOException(e)); }
    }

    int version() { return version + (arrived.isEmpty() ? 0 : 1); }
    int low() { return low; }
    int high() { return high; }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private static int slot(int cx, int cz) { return (cz & 15) << 4 | cx & 15; }

    /** Any thread. */
    void put(Chunk chunk) { arrived.add(chunk); }

    /** The surface at a column, or NONE. Any thread. */
    int height(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        var region = regions.get(key(bx >> 8, bz >> 8));
        if (finished) {
            var level = region == null ? null : region.levels[0];
            if (level != null) return level.height[(bz & 255) << 8 | bx & 255];
            // Close enough where nobody looks closely.
            var heights = grid;
            int gx = Math.floorDiv(bx - GRID_WEST, CELL), gz = Math.floorDiv(bz - GRID_NORTH, CELL);
            return heights == null || gx < 0 || gz < 0 || gx >= WIDE || gz >= TALL ? NONE : heights[gz * WIDE + gx];
        }
        if (region == null) return NONE;
        for (int i = 0; i < LEVELS; i++) {
            var level = region.levels[i];
            if (level != null) return level.height[(bz & 255) >> i << level.bits | (bx & 255) >> i];
        }
        return NONE;
    }

    /** Takes over the chunks that arrived. Map thread only, like all that follows. */
    void merge() {
        boolean any = false;
        for (Chunk chunk; (chunk = arrived.poll()) != null; ) {
            var region = region(chunk.cx >> 4, chunk.cz >> 4, true);
            int slot = slot(chunk.cx, chunk.cz);
            if (!store(region, chunk)) continue;
            any = true;
            region.known.set(slot);
            // Light and shade reach into the chunks around it.
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                var near = regions.get(key(chunk.cx + dx >> 4, chunk.cz + dz >> 4));
                if (near != null && near.levels[0] != null && near.known.get(slot(chunk.cx + dx, chunk.cz + dz))) near.stale.set(slot(chunk.cx + dx, chunk.cz + dz));
            }
        }
        if (any) version++;
    }
    private boolean store(Region region, Chunk chunk) {
        var level = region.levels[0];
        boolean differs = false;
        for (int row = 0; row < 16; row++) {
            int to = ((chunk.cz & 15) * 16 + row) * SIDE + (chunk.cx & 15) * 16, from = row * 16;
            differs |= !Arrays.equals(level.height, to, to + 16, chunk.height, from, from + 16) || !Arrays.equals(region.plain, to, to + 16, chunk.top, from, from + 16)
                    || !Arrays.equals(level.wall, to, to + 16, chunk.wall, from, from + 16);
            System.arraycopy(chunk.height, from, level.height, to, 16);
            System.arraycopy(chunk.top, from, region.plain, to, 16);
            System.arraycopy(chunk.wall, from, level.wall, to, 16);
        }
        return differs;
    }

    /** The region with its light up to date, or null when there is no land. */
    Region ready(int x, int z, boolean fine) {
        var region = region(x, z, fine);
        if (!region.stale.isEmpty()) {
            for (int at = region.stale.nextSetBit(0); at >= 0; at = region.stale.nextSetBit(at + 1)) light(region, at & 15, at >> 4);
            region.stale.clear();
        }
        return region.known.isEmpty() ? null : region;
    }
    private Region region(int x, int z, boolean fine) {
        var region = regions.computeIfAbsent(key(x, z), k -> new Region(x, z));
        region.used = ++clock;
        if (!region.read || fine && region.levels[0] == null) read(region);
        return region;
    }

    private void read(Region region) {
        region.read = true;
        var level = new Level(8);
        if (!finished) {
            region.plain = new short[SIDE * SIDE];
            region.levels[0] = level;
            return;
        }
        try (var in = World.unpack("flat/" + region.x + "." + region.z + ".map")) {
            if (in != null) {
                var known = BitSet.valueOf(in.readNBytes(32));
                int size = known.cardinality() * 256;
                var bytes = in.readNBytes(size * 6);
                if (bytes.length != size * 6) throw new IOException("The file is too short");
                // All heights first, then all colours, which packs tighter. The light is already in them.
                var numbers = ByteBuffer.wrap(bytes).asShortBuffer();
                for (var values : new short[][]{level.height, level.top, level.wall}) for (int at = known.nextSetBit(0); at >= 0; at = known.nextSetBit(at + 1))
                    for (int row = 0; row < 16; row++) numbers.get(values, ((at >> 4) * 16 + row) * SIDE + (at & 15) * 16, 16);
                // The coarse levels stay when the finest one is let go.
                if (region.known.isEmpty()) {
                    shrink(level, region.levels[1], 0, 0, 128);
                    shrink(region.levels[1], region.levels[2], 0, 0, 64);
                    region.known.or(known);
                }
            }
        } catch (IOException e) { World.log("Could not read a part of the map", e); }
        region.levels[0] = level;
    }

    /** Reads the exact heights of what this view shows from the side, for the player's marker and for clicks beside a cliff. Not when it shows half the world. */
    void exact(View view) {
        double west = 1e9, east = -1e9, north = 1e9, south = -1e9;
        for (int i = 0; i < 8; i++) {
            var at = view.ground((i & 1) * view.width(), (i >> 1 & 1) * view.height(), i < 4 ? low : high);
            west = Math.min(west, at[0]); east = Math.max(east, at[0]);
            north = Math.min(north, at[1]); south = Math.max(south, at[1]);
        }
        int fromX = (int) Math.floor(west) >> 8, toX = (int) Math.floor(east) >> 8, fromZ = (int) Math.floor(north) >> 8, toZ = (int) Math.floor(south) >> 8;
        if ((toX - fromX + 1L) * (toZ - fromZ + 1L) > KEEP / 2) return;
        for (int z = fromZ; z <= toZ; z++) for (int x = fromX; x <= toX; x++) region(x, z, true);
    }

    /** Lets go of the finest level where nobody looked for longest. */
    void trim() { trim(KEEP); }
    /** The large map was closed, and the small one needs only what is around the player. */
    void rest() { trim(FEW); }
    private void trim(int keep) {
        // What was read while walking exists only here.
        if (!finished) return;
        var fine = regions.values().stream().filter(r -> r.levels[0] != null).toList();
        if (fine.size() <= keep) return;
        fine.stream().map(r -> java.util.Map.entry(r, r.used)).sorted(java.util.Map.Entry.comparingByValue()).limit(fine.size() - keep).forEach(e -> e.getKey().levels[0] = null);
    }

    /** Light from the north-west: slopes, corners and the shadows of higher places. */
    private void light(Region region, int cx, int cz) {
        var level = region.levels[0];
        for (int z = cz * 16; z < cz * 16 + 16; z++) for (int x = cx * 16; x < cx * 16 + 16; x++) {
            int at = z * SIDE + x, h = level.height[at];
            if (h == NONE) continue;
            low = Math.min(low, h);
            high = Math.max(high, h);
            int west = near(region, x - 1, z, h), north = near(region, x, z - 1, h), east = near(region, x + 1, z, h), south = near(region, x, z + 1, h);
            float light = 1 + Math.clamp(2 * h - west - north, -4, 4) * 0.045F;
            if (west > h) light -= 0.05F;
            if (north > h) light -= 0.05F;
            if (east > h) light -= 0.06F;
            if (south > h) light -= 0.06F;
            for (int i = 2; i <= 14; i++) if (near(region, x - i, z - i, h) > h + i * 1.15F) { light *= 0.74F; break; }
            // A little unevenness, as blocks have.
            int noise = (region.x * SIDE + x) * 0x1F1F1F1F ^ (region.z * SIDE + z) * 0x5F356495;
            light += ((noise * 0x2545F491 >>> 27) - 16) * 0.0016F;
            level.top[at] = shade(region.plain[at], light);
        }
        for (int i = 1; i < LEVELS; i++) shrink(region.levels[i - 1] , region.levels[i], cx * 16 >> i, cz * 16 >> i, 16 >> i);
    }
    private int near(Region region, int x, int z, int unknown) {
        var level = region.levels[0];
        if ((x | z) < 0 || x >= SIDE || z >= SIDE) {
            var other = regions.get(key(region.x + (x >> 8), region.z + (z >> 8)));
            if (other == null || (level = other.levels[0]) == null) return unknown;
            x &= 255;
            z &= 255;
        }
        int h = level.height[z * SIDE + x];
        return h == NONE ? unknown : h;
    }
    /** Four cells become one. */
    private static void shrink(Level from, Level to, int left, int top, int size) {
        for (int z = top; z < top + size; z++) for (int x = left; x < left + size; x++) {
            int count = 0, height = 0, r = 0, g = 0, b = 0, wr = 0, wg = 0, wb = 0;
            for (int i = 0; i < 4; i++) {
                int at = 2 * z + (i >> 1) << from.bits | 2 * x + (i & 1);
                if (from.height[at] == NONE) continue;
                count++;
                height += from.height[at];
                int c = from.top[at], w = from.wall[at];
                r += c >> 11 & 31; g += c >> 5 & 63; b += c & 31;
                wr += w >> 11 & 31; wg += w >> 5 & 63; wb += w & 31;
            }
            int at = z << to.bits | x;
            if (count == 0) { to.height[at] = NONE; continue; }
            int half = count / 2;
            to.height[at] = (short) Math.round((float) height / count);
            to.top[at] = (short) ((r + half) / count << 11 | (g + half) / count << 5 | (b + half) / count);
            to.wall[at] = (short) ((wr + half) / count << 11 | (wg + half) / count << 5 | (wb + half) / count);
        }
    }

    static short pack(int rgb) { return (short) (rgb >> 8 & 0xF800 | rgb >> 5 & 0x7E0 | rgb >> 3 & 31); }
    static short shade(short color, float light) {
        return (short) (Math.clamp(Math.round((color >> 11 & 31) * light), 0, 31) << 11 | Math.clamp(Math.round((color >> 5 & 63) * light), 0, 63) << 5
                | Math.clamp(Math.round((color & 31) * light), 0, 31));
    }
}
