package exiles.map;

import java.io.IOException;

/** The small trees and hedges in Wardenfall. They hide nothing, so they keep their leaves up close. They come with the mod, as one number for each column of blocks. */
final class SmallTrees {
    private static int west, north, wide, tall;
    /** How high their leaves reach, or 0 where there is none. */
    private static final byte[] TOPS = read();

    private SmallTrees() {}
    private static byte[] read() {
        try (var in = World.unpack("trees")) {
            if (in == null) return new byte[0];
            west = in.readShort(); north = in.readShort(); wide = in.readShort(); tall = in.readShort();
            return in.readNBytes(wide * tall);
        } catch (IOException e) { World.log("Could not read the small trees", e); return new byte[0]; }
    }
    /** Whether the leaves here belong to one. Those of a large tree above it do not. */
    static boolean at(int x, int y, int z) {
        int cx = x - west, cz = z - north;
        if (cx < 0 || cz < 0 || cx >= wide || cz >= tall) return false;
        int at = cz * wide + cx;
        return at < TOPS.length && y <= (TOPS[at] & 255);
    }
}