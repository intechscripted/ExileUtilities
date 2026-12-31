package exiles.map;

import exiles.map.Looks.Look;
import exiles.map.Looks.Quad;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import net.minecraft.core.Direction;

/**
 * Turns the blocks of a piece of the world into flat shapes for the graphics card, with the same light and colours as the drawn map.
 * Only sides that can be seen from above are made. For one thread at a time.
 */
final class Carver {
    /** Blocks along each side of a piece. */
    static final int SIDE = 32;
    /** Chunks along each side, and with those around. */
    private static final int WIDE = SIDE / 16, ROW = WIDE + 2;
    /**
     * The kinds of shapes: loose ones, those one can look through, those that fade up close, whole blocks of leaves that do so, and full sides that look up, north, south, west and east.
     * The first three take eight numbers each and the others four. The shaders know what they mean.
     */
    static final int LOOSE = 0, CLEAR = 1, FADING = 2, LEAVES = 3, SIDES = 4, KINDS = 9;
    static int words(int kind) { return kind < LEAVES ? 8 : 4; }
    private static final int EARTH = 0x4A3C31, CUT = 22;
    private static final int WATER = 1, PART = 2, BOTH = 3;
    static final int[] NX = {0, 0, 0, 0, -1, 1}, NY = {-1, 1, 0, 0, 0, 0}, NZ = {0, 0, -1, 1, 0, 0};
    /** A place where nothing is known. */
    static final int UNKNOWN = Integer.MIN_VALUE;

    /** What the first three kinds are sorted by: eight directions around, from the east over the south, and then all others, such as those that look up. */
    static final int WAYS = 9;
    /**
     * What is in a piece. The shapes are sorted by their kind, and the starts say at which number each kind begins.
     * The first three kinds have a start for each direction as well, so that those that look away can be left out.
     */
    record Piece(ByteBuffer shapes, int[] starts, int[][] ways, int low, int high) {}
    private static int way(Quad q) {
        if (Math.abs(q.ny()) > 0.02F) return 8;
        double at = Math.atan2(q.nz(), q.nx()) / (Math.PI / 4);
        return Math.abs(at - Math.rint(at)) < 0.02 ? (int) Math.rint(at) & 7 : 8;
    }

    private final Scene scene;
    private final Looks looks;
    private final Skins skins;
    private final Quad[] water = new Quad[6];
    private final int[][] parts = new int[KINDS][1 << 13];
    /** Where in the order those that one can look through come. */
    private final int[][] turns = new int[SIDES][1 << 10];
    private final int[] sizes = new int[KINDS];
    private final Scene.Chunk[] chunks = new Scene.Chunk[ROW * ROW];
    private int west, north, low, high;

    Carver(Scene scene, Looks looks, Skins skins) {
        this.scene = scene;
        this.looks = looks;
        this.skins = skins;
        water[1] = looks.water;
        for (int d = 2; d < 6; d++) {
            // The surface of the water runs down its sides.
            var q = Looks.side(Direction.values()[d], 0, 0, 0, 1, 1, 1, looks.water.texture(), Looks.WATER, 0xFFFFFF);
            water[d] = new Quad(q.x(), q.y(), q.z(), q.ax(), q.ay(), q.az(), q.bx(), q.by(), q.bz(), q.nx(), q.ny(), q.nz(), q.far(), q.texture(), q.x(), q.z(), q.ax(), q.az(), q.bx(), q.bz(), Looks.WATER, 0xFFFFFF, 1);
        }
    }

    /** Null when it was stopped. */
    Piece carve(int px, int pz, BooleanSupplier stop) {
        west = px * SIDE;
        north = pz * SIDE;
        low = 320;
        high = -64;
        Arrays.fill(sizes, 0);
        for (int z = -1; z <= WIDE; z++) for (int x = -1; x <= WIDE; x++) {
            int cx = (west >> 4) + x, cz = (north >> 4) + z;
            chunks[(z + 1) * ROW + x + 1] = scene.region(cx >> 4, cz >> 4).chunk(cx, cz);
        }
        for (int cz = 0; cz < WIDE; cz++) for (int cx = 0; cx < WIDE; cx++) {
            if (stop.getAsBoolean()) return null;
            var chunk = chunks[(cz + 1) * ROW + cx + 1];
            if (chunk == null) continue;
            for (int i = 0; i < chunk.sections().length; i++) section(chunk, chunk.sections()[i], cx << 4, (chunk.bottom() + i) << 4, cz << 4);
            for (int d = 2; d < 6; d++) if (chunks[(cz + 1 + NZ[d]) * ROW + cx + 1 + NX[d]] == null) edge(chunk, cx << 4, cz << 4, d);
        }
        Arrays.fill(chunks, null);
        return pack(parts, turns, sizes, low, high);
    }
    static Piece pack(int[][] parts, int[][] turns, int[] sizes, int low, int high) {
        int count = 0;
        var starts = new int[KINDS + 1];
        for (int k = 0; k < KINDS; k++) { starts[k] = count; count += sizes[k] * words(k); }
        starts[KINDS] = count;
        var out = ByteBuffer.allocateDirect(Math.max(4, count) * 4).order(ByteOrder.nativeOrder());
        var ints = out.asIntBuffer();
        var ways = new int[LEAVES][WAYS + 1];
        for (int k = 0; k < KINDS; k++) {
            if (k < LEAVES) Arrays.fill(ways[k], starts[k]);
            if (sizes[k] == 0) continue;
            if (k > LEAVES) { ints.put(parts[k], 0, sizes[k] * words(k)); continue; }
            // From the lowest to the highest, because everything is seen from above.
            var order = new long[sizes[k]];
            for (int i = 0; i < order.length; i++) order[i] = (long) turns[k][i] << 32 | i;
            Arrays.sort(order);
            for (long next : order) {
                ints.put(parts[k], (int) next * words(k), words(k));
                if (k < LEAVES) ways[k][(int) (next >>> 48) + 1] += words(k);
            }
            if (k < LEAVES) for (int i = 1; i <= WAYS; i++) ways[k][i] += ways[k][i - 1] - starts[k];
        }
        return new Piece(out, starts, ways, low, high);
    }
    /** Makes room for one more shape and returns where it goes. */
    private int[] room(int kind, int turn) {
        int words = words(kind), n = sizes[kind]++;
        if (parts[kind].length < (n + 1) * words) parts[kind] = Arrays.copyOf(parts[kind], parts[kind].length * 2);
        if (kind < SIDES) {
            if (turns[kind].length <= n) turns[kind] = Arrays.copyOf(turns[kind], turns[kind].length * 2);
            turns[kind][n] = turn;
        }
        at = n * words;
        return parts[kind];
    }
    private int at;
    /** What is at this place. The place is counted from the corner of the piece, and may be a chunk beside it. */
    private int at(int x, int y, int z) {
        var chunk = chunks[((z >> 4) + 1) * ROW + (x >> 4) + 1];
        return chunk == null ? UNKNOWN : y < -64 ? Scene.FILL : chunk.at(x, y, z);
    }
    private Look look(int value) { return value >> 4 <= 0 ? Looks.NOTHING : looks.of(value >> 4); }
    private static boolean open(int value) { return value != Scene.FILL && value != UNKNOWN; }

    private void section(Scene.Chunk chunk, Scene.Section section, int left, int bottom, int top) {
        if (section == Scene.AIR || section == Scene.FILLED) return;
        for (int i = 0; i < 4096; i++) {
            if ((section.air() >>> ((i >> 10) << 4 | (i >> 6 & 3) << 2 | i >> 2 & 3) & 1) != 0) { i |= 3; continue; }
            int value = section.at(i), x = left + (i & 15), y = bottom + (i >> 8), z = top + (i >> 4 & 15);
            if (value >> 4 == 0) continue;
            if (value == Scene.FILL) {
                for (int d = 1; d < 6; d++) {
                    int next = at(x + NX[d], y + NY[d], z + NZ[d]);
                    if (open(next) && !look(next).solid()) earth(chunk, x, y, z, d, 0.22F, look(next).wet() ? 31 : 0);
                }
                continue;
            }
            var look = look(value);
            if (look.empty()) continue;
            boolean leaf = fades(look, chunk, x, y, z);
            if (look.wet()) for (int d = 1; d < 6; d++) {
                int next = at(x + NX[d], y + NY[d], z + NZ[d]);
                if (!open(next)) continue;
                var beside = look(next);
                if (!beside.wet() && !beside.solid()) shape(CLEAR, chunk, x, y, z, water[d], Math.max(next & 15, value & 15), 0, WATER, 0);
            }
            if (leaf && look.faces() != null && plain(look)) { cube(chunk, look, x, y, z); continue; }
            if (look.faces() != null) for (int d = 1; d < 6; d++) {
                int next = at(x + NX[d], y + NY[d], z + NZ[d]);
                if (next == Scene.FILL || next == UNKNOWN && chunk.top()[(z & 15) << 4 | x & 15] - y > CUT) continue;
                var beside = next == UNKNOWN ? Looks.NOTHING : look(next);
                if (beside.solid() || look.clear() && beside.block() == look.block()) continue;
                int light = next == UNKNOWN ? 15 : next & 15, depth = beside.wet() ? depth(x + NX[d], y + NY[d], z + NZ[d], d) : 0;
                var quads = look.faces()[d];
                for (int k = 0; k < quads.length; k++) {
                    var q = quads[k];
                    boolean full = !leaf && (look.solid() && k == 0 || skins.of(q.texture()).full());
                    if (full && side(chunk, x, y, z, d, q, light, look.solid() && next != UNKNOWN, depth)) continue;
                    shape(leaf ? FADING : full ? LOOSE : CLEAR, chunk, x, y, z, q, light, depth, 0, k);
                }
            }
            else if (look.parts().length > 0) {
                int depth = look.wet() ? depth(x, y, z, 1) : 0;
                var backs = backs(look);
                for (int k = 0; k < look.parts().length; k++) {
                    var q = look.parts()[k];
                    if (backs[k] != BACK && q.ny() > -0.99F && !hidden(q, x, y, z)) shape(leaf ? FADING : skins.of(q.texture()).full() ? LOOSE : CLEAR, chunk, x, y, z, q, value & 15, depth, backs[k] == FRONT ? BOTH : PART, k);
                }
            }
        }
    }
    /** Plants have a front and a back in the same place. Together they are one shape, which is seen from both sides. */
    private static final byte FRONT = 1, BACK = 2;
    private final java.util.IdentityHashMap<Look, byte[]> backs = new java.util.IdentityHashMap<>();
    private byte[] backs(Look look) {
        return backs.computeIfAbsent(look, l -> {
            var all = l.parts();
            var found = new byte[all.length];
            for (int i = 0; i < all.length; i++) for (int j = i + 1; j < all.length && found[i] == 0; j++) if (found[j] == 0 && back(all[i], all[j])) { found[i] = FRONT; found[j] = BACK; }
            return found;
        });
    }
    private static boolean back(Quad q, Quad r) {
        if (Math.abs(q.ny()) > 0.02F || q.texture() != r.texture() || q.tint() != r.tint() || q.color() != r.color() || q.nx() * r.nx() + q.ny() * r.ny() + q.nz() * r.nz() > -0.999F || Math.abs(q.far() + r.far()) > 0.002F) return false;
        float la = 1 / (q.ax() * q.ax() + q.ay() * q.ay() + q.az() * q.az()), lb = 1 / (q.bx() * q.bx() + q.by() * q.by() + q.bz() * q.bz());
        for (int i = 0; i < 4; i++) {
            float a = i & 1, b = i >> 1, x = q.x() + (q.ax() * la) * a + (q.bx() * lb) * b, y = q.y() + (q.ay() * la) * a + (q.by() * lb) * b, z = q.z() + (q.az() * la) * a + (q.bz() * lb) * b;
            // On the back, the texture is mirrored from left to right. One of the edges goes up, and the other one across.
            boolean up = Math.abs(q.ay()) > Math.abs(q.by());
            float ma = up ? a : 1 - a, mb = up ? 1 - b : b;
            if (along(r, x, y, z) < -0.01F || along(r, x, y, z) > 1.01F || down(r, x, y, z) < -0.01F || down(r, x, y, z) > 1.01F) return false;
            if (Math.abs(u(r, x, y, z) - (q.u() + ma * q.ua() + mb * q.ub())) > 0.01F || Math.abs(v(r, x, y, z) - (q.v() + ma * q.va() + mb * q.vb())) > 0.01F) return false;
        }
        return true;
    }
    /** Whether a part of a block lies flat against a solid block beside it. */
    private boolean hidden(Quad q, int x, int y, int z) {
        int nx = Math.round(q.nx()), ny = Math.round(q.ny()), nz = Math.round(q.nz());
        if (Math.abs(q.nx()) + Math.abs(q.ny()) + Math.abs(q.nz()) > 1.001F || Math.abs(q.far() - (nx + ny + nz > 0 ? 1 : 0)) > 0.001F) return false;
        int next = at(x + nx, y + ny, z + nz);
        return next == Scene.FILL || open(next) && look(next).solid();
    }
    /** Leaves with the same texture on all sides. */
    private static boolean plain(Look look) {
        Quad first = null;
        for (var side : look.faces()) {
            if (side.length != 1) return false;
            if (first == null) first = side[0];
            if (side[0].texture() != first.texture() || side[0].tint() != first.tint() || side[0].color() != first.color()) return false;
        }
        return true;
    }
    /** All sides of a block of leaves together. */
    private void cube(Scene.Chunk chunk, Look look, int x, int y, int z) {
        int seen = 0, lights = 0;
        for (int d = 1; d < 6; d++) {
            int next = at(x + NX[d], y + NY[d], z + NZ[d]);
            if (next == Scene.FILL || next != UNKNOWN && look(next).solid()) continue;
            seen |= 1 << d - 1;
            lights |= (next == UNKNOWN ? 15 : next & 15) << (d - 1) * 4;
        }
        if (seen == 0) return;
        var q = look.faces()[1][0];
        var to = room(LEAVES, y + 64);
        to[at] = x | z << 6 | y + 64 << 12 | seen << 21;
        to[at + 1] = color(chunk, x, z, q, 1) | Areas.at(west + x, north + z) << 24;
        to[at + 2] = lights;
        to[at + 3] = skins.of(q.texture()).code() << 8;
        low = Math.min(low, y);
        high = Math.max(high, y + 1);
    }
    /** The cut through the ground at the end of the world. */
    private void edge(Scene.Chunk chunk, int left, int top, int d) {
        for (int i = 0; i < 16; i++) {
            int x = left + (d < 4 ? i : d == 4 ? 0 : 15), z = top + (d < 4 ? d == 2 ? 0 : 15 : i), ground = chunk.top()[(z & 15) << 4 | x & 15];
            for (int y = Math.max(-64, ground - CUT); y <= ground; y++) if (at(x, y, z) == Scene.FILL)
                earth(chunk, x, y, z, d, (1 - 0.6F * (ground - y) / CUT) * (d > 3 ? 0.75F : 1) * ((y & 1) == 0 ? 1 : 0.93F), 0);
        }
    }
    private void earth(Scene.Chunk chunk, int x, int y, int z, int d, float dim, int depth) {
        int color = Math.round((EARTH & 255) * dim) << 16 | Math.round((EARTH >> 8 & 255) * dim) << 8 | Math.round((EARTH >> 16) * dim);
        side(chunk, x, y, z, d, 0, color, skins.white, 15, -1, 0, depth);
    }
    /** Leaves get clear up close, and so does what grows on them. A tall plant is two blocks high. */
    private boolean fades(Look look, Scene.Chunk chunk, int x, int y, int z) {
        for (int i = 0; i < 2 && Looks.growth(look); i++) look = look(Math.max(0, chunk.at(x, --y, z)));
        return Looks.leaf(look) && !SmallTrees.at(west + x, y, north + z);
    }
    /** How many blocks of water are above this place, or before it for a side. */
    private int depth(int x, int y, int z, int d) {
        int up = 0, out = 0;
        while (up < 30 && open(at(x, y + up, z)) && look(at(x, y + up, z)).wet()) up++;
        if (d == 1) return up;
        while (out < 14 && open(at(x + NX[d] * out, y, z + NZ[d] * out)) && look(at(x + NX[d] * out, y, z + NZ[d] * out)).wet()) out++;
        return Math.min(up, out == 14 ? 30 : out);
    }
    /** The colour of a shape, with the shade that its direction has. */
    private static int color(Scene.Chunk chunk, int x, int z, Quad q, float shade) {
        float r, g, b;
        if (q.tint() == Looks.PLAIN) { r = q.color() >> 16 & 255; g = q.color() >> 8 & 255; b = q.color() & 255; }
        else { int c = chunk.tint(q.tint(), x, z); r = (c >> 11 & 31) * 255 / 31F; g = (c >> 5 & 63) * 255 / 63F; b = (c & 31) * 255 / 31F; }
        return Math.round(b * shade) << 16 | Math.round(g * shade) << 8 | Math.round(r * shade);
    }
    /** For each direction: along which axis the first and the second edge of a full side run. Both run up, so a side starts at the corner with the lowest numbers. */
    private static final int[] AX = {1, 1, 1, 1, 0, 0}, AZ = {0, 0, 0, 0, 1, 1}, BY = {0, 0, 1, 1, 1, 1}, BZ = {1, 1, 0, 0, 0, 0};
    /** A full side with an even texture. Returns false when the texture lies on it in another way. */
    private boolean side(Scene.Chunk chunk, int x, int y, int z, int d, Quad q, int light, boolean smooth, int depth) {
        float px = d == 5 ? 1 : 0, py = d == 1 ? 1 : 0, pz = d == 3 ? 1 : 0;
        float u = u(q, px, py, pz), v = v(q, px, py, pz), ua = u(q, px + AX[d], py, pz + AZ[d]) - u, va = v(q, px + AX[d], py, pz + AZ[d]) - v, ub = u(q, px, py + BY[d], pz + BZ[d]) - u, vb = v(q, px, py + BY[d], pz + BZ[d]) - v;
        // It may be turned or mirrored, but has to cover the side exactly.
        boolean across = even(ua, 1) && even(vb, 1) && even(va, 0) && even(ub, 0), other = even(va, 1) && even(ub, 1) && even(ua, 0) && even(vb, 0);
        if (!across && !other || !even(u, 0) && !even(u, 1) || !even(v, 0) && !even(v, 1)) return false;
        int levels = light * 0x11111111, dark = 0;
        if (smooth) {
            levels = 0;
            int fx = x + NX[d], fy = y + NY[d], fz = z + NZ[d];
            for (int i = 0; i < 8; i++) {
                int a = i == 0 ? -1 : i == 1 ? 1 : i < 4 ? 0 : (i & 1) * 2 - 1, b = i < 2 ? 0 : i == 2 ? -1 : i == 3 ? 1 : (i >> 1 & 1) * 2 - 1;
                int value = at(fx + AX[d] * a, fy + BY[d] * b, fz + AZ[d] * a + BZ[d] * b);
                if (value == Scene.FILL || value != UNKNOWN && look(value).solid()) dark |= 1 << i;
                else levels |= (value == UNKNOWN ? light : value & 15) << i * 4;
            }
        }
        side(chunk, x, y, z, d, (other ? 1 : 0) | (u > 0.5F ? 2 : 0) | (v > 0.5F ? 4 : 0), color(chunk, x, z, q, q.shade()), skins.of(q.texture()), light, levels, dark, depth);
        return true;
    }
    private static boolean even(float value, int wanted) { return Math.abs(Math.abs(value) - wanted) < 0.004F; }
    private static float along(Quad q, float x, float y, float z) { return (x - q.x()) * q.ax() + (y - q.y()) * q.ay() + (z - q.z()) * q.az(); }
    private static float down(Quad q, float x, float y, float z) { return (x - q.x()) * q.bx() + (y - q.y()) * q.by() + (z - q.z()) * q.bz(); }
    private static float u(Quad q, float x, float y, float z) { return q.u() + along(q, x, y, z) * q.ua() + down(q, x, y, z) * q.ub(); }
    private static float v(Quad q, float x, float y, float z) { return q.v() + along(q, x, y, z) * q.va() + down(q, x, y, z) * q.vb(); }
    private void side(Scene.Chunk chunk, int x, int y, int z, int d, int way, int color, Skins.Skin skin, int light, int levels, int dark, int depth) {
        var to = room(SIDES + d - 1, 0);
        to[at] = x | z << 6 | y + 64 << 12 | d << 21 | way << 24 | light << 27;
        to[at + 1] = color | Areas.at(west + x, north + z) << 24;
        to[at + 2] = levels;
        to[at + 3] = dark | skin.code() << 8 | wet(chunk, x, z, depth) << 24;
        low = Math.min(low, y);
        high = Math.max(high, y + 1);
    }
    /** How deep something is under water and which colour that has, in 8 bits. */
    private int wet(Scene.Chunk chunk, int x, int z, int depth) { return depth == 0 ? 0 : Math.min(depth, 31) | skins.water(chunk.tint(Looks.WATER, x, z) & 0xFFFF) << 5; }

    private static int two(float a, float b, float scale) { return Math.round(a * scale) & 0xFFFF | Math.round(b * scale) << 16; }
    private static int small(float v) { return Math.clamp(Math.round(v * 64), -128, 127) & 255; }
    /** Anything flat. */
    private void shape(int kind, Scene.Chunk chunk, int x, int y, int z, Quad q, int light, int depth, int flags, int layer) {
        // The surface of the water comes after what is in it.
        var to = room(kind, (flags == BOTH ? 8 : way(q)) << 16 | (y + 64) * 2 + (flags == WATER ? 1 : 0));
        // The sides were divided by their length squared.
        float la = 1 / (q.ax() * q.ax() + q.ay() * q.ay() + q.az() * q.az()), lb = 1 / (q.bx() * q.bx() + q.by() * q.by() + q.bz() * q.bz());
        to[at] = two(x + q.x(), z + q.z(), 256);
        to[at + 1] = Math.clamp(Math.round((y + q.y() + 64) * 64), 0, 32767) | Math.min(layer, 7) << 15 | flags << 18 | light << 20 | Areas.at(west + x, north + z) << 24;
        to[at + 2] = two(q.ax() * la, q.ay() * la, 1024);
        to[at + 3] = two(q.az() * la, q.bx() * lb, 1024);
        to[at + 4] = two(q.by() * lb, q.bz() * lb, 1024);
        to[at + 5] = color(chunk, x, z, q, q.shade()) | wet(chunk, x, z, depth) << 24;
        to[at + 6] = small(q.u()) | small(q.v()) << 8 | small(q.ua()) << 16 | small(q.va()) << 24;
        to[at + 7] = small(q.ub()) | small(q.vb()) << 8 | skins.of(q.texture()).code() << 16;
        low = Math.min(low, y);
        high = Math.max(high, y + 1);
    }
}