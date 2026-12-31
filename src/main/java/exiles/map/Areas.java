package exiles.map;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The named areas of the world and where each of them ends. The borders come with the mod, as one number for 2 by 2 blocks. */
final class Areas {
    /** The colour is RGB. The place is where its name is written. */
    record Area(String name, int color, int x, int y, int z) {}
    /** In the order of their numbers in the file, from 1. The shader has the same colours. */
    static final List<Area> ALL = List.of(new Area("Wardenfall", 0x7EC850, 40, 115, 255), new Area("Amethyst Forest", 0xB77CFF, 564, 229, 711),
            new Area("Wetlands", 0x4FB39A, -676, 55, 676), new Area("Desert", 0xE8CF7A, -603, 91, -297), new Area("Badlands", 0xD9773B, -162, 135, 61),
            new Area("Volcano", 0xE2483A, 528, 247, -401), new Area("Deadlands", 0x9BA6B8, -1318, 99, -419), new Area("Sculk City", 0x2CB8B8, 278, 213, 45),
            new Area("Ocean", 0x4EA1FF, -81, 50, 1321));
    /** Outside of the world. */
    static final int NOWHERE = 255;
    private static final int WIDE = 1565, TALL = 1360, FAR = 15;

    private Areas() {}

    /** Read when somebody asks for the first time. */
    private static final class Land {
        static final byte[] CELLS = read();
        private static byte[] read() {
            var cells = new byte[WIDE * TALL];
            try (var in = World.unpack("areas")) {
                if (in != null) in.readFully(cells);
            } catch (IOException e) { World.log("Could not read the areas", e); }
            return measured(cells);
        }
    }
    /** Adds how far it is to the nearest border, in thirds of a cell while it counts. */
    static byte[] measured(byte[] cells) {
        var far = new short[cells.length];
        for (int i = 0; i < cells.length; i++) {
            int x = i % WIDE, z = i / WIDE;
            boolean edge = x == 0 || z == 0 || x == WIDE - 1 || z == TALL - 1 || cells[i - 1] != cells[i] || cells[i + 1] != cells[i] || cells[i - WIDE] != cells[i] || cells[i + WIDE] != cells[i];
            far[i] = (short) (edge ? 0 : 3 * FAR + 9);
        }
        for (int z = 1; z < TALL - 1; z++) for (int x = 1; x < WIDE - 1; x++) near(far, z * WIDE + x, -1, -WIDE, -WIDE - 1, -WIDE + 1);
        for (int z = TALL - 2; z > 0; z--) for (int x = WIDE - 2; x > 0; x--) near(far, z * WIDE + x, 1, WIDE, WIDE + 1, WIDE - 1);
        var result = new byte[cells.length];
        for (int i = 0; i < cells.length; i++) result[i] = (byte) (cells[i] == 0 ? NOWHERE : Math.min(FAR, far[i] / 3) << 4 | cells[i]);
        return result;
    }
    private static void near(short[] far, int i, int beside, int above, int corner, int other) {
        far[i] = (short) Math.min(far[i], Math.min(Math.min(far[i + beside], far[i + above]) + 3, Math.min(far[i + corner], far[i + other]) + 4));
    }

    /** The number of the area in the lower four bits. Above them is how far its border is, in steps of two blocks. */
    static int at(int x, int z) {
        int cx = x - World.WEST >> 1, cz = z - World.NORTH >> 1;
        return cx < 0 || cz < 0 || cx >= WIDE || cz >= TALL ? NOWHERE : Land.CELLS[cz * WIDE + cx] & 255;
    }
    /** The number of the area, or 0 outside. */
    static int number(int x, int z) {
        int at = at(x, z);
        return at == NOWHERE ? 0 : at & 15;
    }

    /** The ground here. The land around it is lower than the trees and roofs on it. */
    private static int foot(Terrain land, int x, int z) {
        int low = Integer.MAX_VALUE;
        for (int dz = -8; dz <= 8; dz += 4) for (int dx = -8; dx <= 8; dx += 4) {
            int height = land.height(x + dx, z + dz);
            if (height != Terrain.NONE) low = Math.min(low, height);
        }
        return low == Integer.MAX_VALUE ? Terrain.NONE : low;
    }
    private static final Map<Integer, float[]> borders = new HashMap<>();
    /** The border of an area as pieces of this many blocks: x and z of both ends and the height of the land, one after the other. For the render thread. */
    static float[] border(int number, int step, Terrain land) {
        return borders.computeIfAbsent(number << 8 | step, k -> {
            var all = new ArrayList<float[]>();
            for (int z = World.NORTH; z < World.SOUTH; z += step) for (int x = World.WEST; x < World.EAST; x += step) {
                if (number(x + step / 2, z + step / 2) != number) continue;
                for (int side = 0; side < 4; side++) {
                    int ox = side == 0 ? -step : side == 1 ? step : 0, oz = side == 2 ? -step : side == 3 ? step : 0;
                    if (number(x + ox + step / 2, z + oz + step / 2) == number) continue;
                    int height = foot(land, x + (ox + step) / 2, z + (oz + step) / 2);
                    if (height == Terrain.NONE) continue;
                    float x0 = side == 1 ? x + step : x, z0 = side == 3 ? z + step : z;
                    all.add(new float[]{x0, z0, side < 2 ? x0 : x0 + step, side < 2 ? z0 + step : z0, height});
                }
            }
            var result = new float[all.size() * 5];
            for (int i = 0; i < all.size(); i++) System.arraycopy(all.get(i), 0, result, i * 5, 5);
            return result;
        });
    }
}