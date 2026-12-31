package exiles.map;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

/**
 * The blocks of the world that can be seen from outside, for the map in 3D. They come with the mod, in one file for 16 by 16 chunks.
 * A cell holds a block state and the light in it. Rock that nobody can see is only filled in. Any thread may read.
 */
final class Scene {
    /** A cell that nobody can look into. */
    static final int FILL = -1;
    /** Air in full light. */
    static final int SKY = 15;
    private static final int MAGIC = 0x45554235;
    static final Section AIR = new Section(null, new int[]{SKY}), FILLED = new Section(null, new int[]{FILL});

    /**
     * 16 by 16 by 16 cells, sorted by height, then z, then x. Without cells, all are the same. Two cells share a byte when there are only a few kinds.
     * The air has one bit for each 4 by 4 by 4 cells, in the same order, which is set when there is nothing else in them.
     */
    record Section(byte[] cells, int[] palette, long air) {
        Section(byte[] cells, int[] palette) { this(cells, palette, open(cells, palette)); }
        private static long open(byte[] cells, int[] palette) {
            if (cells == null) return palette[0] >> 4 == 0 ? -1 : 0;
            var whole = new Section(cells, palette, 0);
            long air = -1;
            for (int i = 0; i < 4096; i++) if (whole.at(i) >> 4 != 0) air &= ~(1L << ((i >> 10) << 4 | (i >> 6 & 3) << 2 | i >> 2 & 3));
            return air;
        }
        int at(int index) { return cells == null ? palette[0] : cells.length == 4096 ? palette[cells[index] & 255] : palette[cells[index >> 1] >> ((index & 1) << 2) & 15]; }
    }
    /** One chunk. The bottom is the height of its first section, divided by 16. The tints are for grass, leaves, dry leaves and water. */
    record Chunk(int bottom, Section[] sections, short[] top, short[][] tints, int highest) {
        Section section(int sy) { int i = sy - bottom; return i < 0 ? FILLED : i >= sections.length ? AIR : sections[i]; }
        int at(int x, int y, int z) { return section(y >> 4).at((y & 15) << 8 | (z & 15) << 4 | x & 15); }
        /** The colour of grass, leaves, dry leaves or water at a place. */
        int tint(int kind, int x, int z) { var all = tints[kind]; return all[all.length == 1 ? 0 : (z & 15) << 4 | x & 15]; }
        long size() {
            long size = 700;
            for (var tint : tints) size += tint.length * 2L;
            for (var s : sections) if (s.cells != null) size += s.cells.length + 100 + s.palette.length * 4L;
            return size;
        }
    }
    /** 16 by 16 chunks. */
    static final class Region {
        private final int x, z;
        private final Chunk[] chunks = new Chunk[256];
        private volatile boolean read;
        private volatile long used;
        private long size;
        /** No block is higher than this. Without any chunk, it is the lowest number. */
        int high = Integer.MIN_VALUE;
        private Region(int x, int z) { this.x = x; this.z = z; }
        /** The chunk, or null outside the world. */
        Chunk chunk(int cx, int cz) { return chunks[(cz & 15) << 4 | cx & 15]; }
    }

    /** How many bytes stay in memory for the minimap, and while the large map is open. The whole world takes about 300 MB. */
    private static final long FEW = 24L << 20, MANY = Math.clamp(Runtime.getRuntime().maxMemory() / 8, 64L << 20, 340L << 20);
    private volatile boolean busy;
    private final ConcurrentHashMap<Long, Region> regions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> states = new ConcurrentHashMap<>();
    private final AtomicLong clock = new AtomicLong();

    static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** Reads its file when nobody looked at it for a while. */
    Region region(int x, int z) {
        var region = regions.computeIfAbsent(key(x, z), k -> new Region(x, z));
        region.used = clock.incrementAndGet();
        if (!region.read) synchronized (region) { if (!region.read) { read(region); region.read = true; } }
        return region;
    }
    /** Whether the large map is open. */
    void busy(boolean on) {
        busy = on;
        trim();
    }
    /** Lets go of places that nobody looked at for longest. */
    synchronized void trim() {
        long most = busy ? MANY : FEW, size = 0;
        for (var region : regions.values()) if (region.read) size += region.size;
        if (size <= most) return;
        // Other threads use them meanwhile, so the order is taken from one moment.
        for (var region : regions.values().stream().filter(r -> r.read).map(r -> java.util.Map.entry(r, r.used)).sorted(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).toList()) {
            regions.remove(key(region.x, region.z), region);
            if ((size -= region.size) <= most * 3 / 4) return;
        }
    }

    /** Numbers of block states change with every version of the game. Names stay. */
    private int state(String name) {
        return states.computeIfAbsent(name, text -> {
            try { return Block.getId(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState()); }
            catch (CommandSyntaxException e) { return 0; }
        });
    }
    private void read(Region region) {
        try (var file = World.unpack("blocks/" + region.x + "." + region.z + ".blocks")) {
            if (file == null) return;
            var in = new DataInputStream(new BufferedInputStream(file, 1 << 16));
            if (in.readInt() != MAGIC) throw new IOException("This is another kind of file");
            var ids = new int[in.readInt()];
            for (int i = 0; i < ids.length; i++) ids[i] = state(in.readUTF());
            int count = in.readShort(), high = Integer.MIN_VALUE;
            long size = 0;
            for (int i = 0; i < count; i++) {
                int slot = in.readUnsignedByte();
                in.readBoolean();
                int bottom = in.readByte();
                var sections = new Section[in.readUnsignedByte()];
                for (int s = 0; s < sections.length; s++) {
                    int kinds = in.readUnsignedShort(), length = kinds > 16 ? 4096 : 2048;
                    var palette = new int[Math.max(1, kinds)];
                    for (int k = 0; k < palette.length; k++) { int value = in.readInt(); palette[k] = value < 0 ? FILL : ids[value >> 4] << 4 | value & 15; }
                    var cells = kinds == 0 ? null : in.readNBytes(length);
                    if (cells != null && cells.length != length) throw new IOException("The file is too short");
                    sections[s] = cells != null ? new Section(cells, palette) : palette[0] == SKY ? AIR : palette[0] == FILL ? FILLED : new Section(null, palette);
                }
                var top = shorts(in);
                int highest = Short.MIN_VALUE;
                for (short t : top) highest = Math.max(highest, t);
                var chunk = new Chunk(bottom, sections, top, new short[][]{tint(shorts(in)), tint(shorts(in)), tint(shorts(in)), tint(shorts(in))}, highest);
                region.chunks[slot] = chunk;
                high = Math.max(high, highest);
                size += chunk.size();
            }
            region.high = high;
            region.size = size;
        } catch (IOException e) { World.log("Could not read a part of the world", e); }
    }
    private static short[] shorts(DataInputStream in) throws IOException {
        var result = new short[256];
        for (int i = 0; i < 256; i++) result[i] = in.readShort();
        return result;
    }
    /** A single number when all are the same, which saves a lot of memory. */
    private static short[] tint(short[] all) {
        for (short v : all) if (v != all[0]) return all;
        return new short[]{all[0]};
    }
}
