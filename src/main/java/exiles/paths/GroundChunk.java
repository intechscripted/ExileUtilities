package exiles.paths;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * The places to stand in one chunk. Every column lists its floors, lowest first, with the room above each.
 * Heights count half blocks from the bottom of the world.
 */
final class GroundChunk {
    /** What a block means for walking. The other bits hold the bottom and top of a solid block. */
    static final int OPEN = 0, SOLID = 1, BARRED = 2, SWIM = 3, HARM = 4, CLIMB = 5;
    /** The highest height that fits. */
    static final int LIMIT = 1023;
    /** The room that a player needs. */
    static final int TALL = 4;

    interface Blocks {
        /** Whether these 16 layers hold nothing at all. */
        boolean empty(int section);
        int at(int x, int y, int z);
    }

    static int solid(int bottom, int top) { return SOLID | bottom << 4 | top << 8; }

    private final short[] start;
    private final int[] floors;

    private GroundChunk(short[] start, int[] floors) {
        this.start = start;
        this.floors = floors;
    }

    static int floor(int spot) { return spot & LIMIT; }
    static int ceiling(int spot) { return spot >>> 10 & LIMIT; }
    /** How high a ladder or vine leads from this floor, or 0. */
    static int climb(int spot) { return spot >>> 20 & LIMIT; }
    static boolean water(int spot) { return spot < 0; }

    int first(int x, int z) { return start[(z & 15) << 4 | x & 15]; }
    int end(int x, int z) { return start[((z & 15) << 4 | x & 15) + 1]; }
    int spot(int index) { return floors[index]; }
    int size() { return floors.length; }

    static GroundChunk scan(Blocks blocks, int height) {
        var start = new short[257];
        var out = new int[1024];
        int count = 0;
        height = Math.min(height, LIMIT / 2);
        for (int column = 0; column < 256; column++) {
            int x = column & 15, z = column >> 4, floor = -1, climb = 0, from = count;
            boolean water = false;
            for (int y = 0; y <= height; y++) {
                if (y < height && (y & 15) == 0 && blocks.empty(y >> 4)) { y += 15; continue; }
                int block = y >= height ? BARRED : blocks.at(x, y, z), kind = block & 15, base = y >= height ? LIMIT : y * 2;
                if (kind == OPEN) continue;
                if (kind == CLIMB) {
                    if (floor < 0) { floor = base; climb = base + 2; }
                    else if (base <= Math.max(climb, floor + TALL)) climb = base + 2;
                    continue;
                }
                int ceiling = base + (kind == SOLID ? block >> 4 & 15 : 0);
                if (floor >= 0 && ceiling - floor >= (water ? TALL - 1 : TALL) && count - from < 255) {
                    if (count == out.length) out = Arrays.copyOf(out, count * 2);
                    out[count++] = floor | ceiling << 10 | climb << 20 | (water ? 1 << 31 : 0);
                }
                climb = 0;
                water = kind == SWIM;
                floor = water ? base + 2 : kind == SOLID ? base + (block >> 8 & 15) : -1;
            }
            // Layers that were skipped at the top of the world end in open sky.
            if (floor >= 0 && LIMIT - floor >= TALL && count - from < 255) {
                if (count == out.length) out = Arrays.copyOf(out, count * 2);
                out[count++] = floor | LIMIT << 10 | climb << 20 | (water ? 1 << 31 : 0);
            }
            start[column + 1] = (short) count;
        }
        return new GroundChunk(start, Arrays.copyOf(out, count));
    }

    boolean same(GroundChunk other) { return other != null && Arrays.equals(start, other.start) && Arrays.equals(floors, other.floors); }

    void write(DataOutput out) throws IOException {
        for (int column = 0; column < 256; column++) out.writeByte(start[column + 1] - start[column]);
        for (int spot : floors) out.writeInt(spot);
    }

    static GroundChunk read(DataInput in) throws IOException {
        var start = new short[257];
        int count = 0;
        for (int column = 0; column < 256; column++) {
            count += in.readUnsignedByte();
            if (count > Short.MAX_VALUE) throw new IOException("Damaged ground file");
            start[column + 1] = (short) count;
        }
        var floors = new int[count];
        for (int i = 0; i < count; i++) floors[i] = in.readInt();
        return new GroundChunk(start, floors);
    }
}
