package exiles.map;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/**
 * The finished world inside the mod. It never changes, so nothing has to be recorded:
 * the flat map with its heights, and all blocks that can be seen from outside for the map in 3D.
 */
final class World {
    /** What the map shows of the world, in blocks. */
    static final int WEST = -1800, EAST = 1330, NORTH = -1070, SOUTH = 1650;
    /** Where there is no land, as a pixel. */
    static final int OUTSIDE = 0xFF211B12;
    private static final String PLACE = "/exiles/map/world/";

    private World() {}

    /** Null when the world has nothing there. */
    static InputStream open(String name) { return World.class.getResourceAsStream(PLACE + name); }
    /** The same for a packed file of numbers. */
    static DataInputStream unpack(String name) {
        var file = open(name);
        return file == null ? null : new DataInputStream(new InflaterInputStream(file, new java.util.zip.Inflater(), 1 << 14));
    }
    static void log(String text, Throwable e) { System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, text, e); }
}
