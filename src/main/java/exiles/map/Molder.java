package exiles.map;

import exiles.map.Looks.Look;
import exiles.map.Looks.Quad;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/**
 * The same as the carver for a map that is further away: blocks have plain colours, and 2, 4 or 8 of them in each direction become one.
 * Each side of such a block has four colours, so the picture has more detail than its shape. For one thread at a time.
 */
final class Molder {
    /** Blocks along each side of a piece, after some of them became one. */
    static final int SIDE = 64;
    private static final int[] NX = Carver.NX, NY = Carver.NY, NZ = Carver.NZ;
    private static final float[] LIGHT = new float[16];
    static { for (int i = 0; i < 16; i++) LIGHT[i] = (float) (0.22 + 0.78 * Math.pow(0.86, 15 - i)); }

    /** How a block looks from one side on average: for each layer red, green, blue, how much it covers, and its tint. */
    private record Mean(float[] layers, int count) {}
    /** Whether a block fills its place, and its colours from each direction. */
    private record Kind(Look look, boolean fills, boolean leaf, Mean[] means) {}

    private final Scene scene;
    private final Looks looks;
    private Kind[] kinds = new Kind[1 << 15];
    private final int[][] parts = new int[Carver.KINDS][1 << 13], turns = new int[Carver.SIDES][1];
    private final int[] sizes = new int[Carver.KINDS];
    private Scene.Chunk[] chunks = {};
    private short[] cells = {}, leaves = {};
    /** Whether leaves are kept apart, so that they can fade. A side then looks only at them, or at all but them. */
    private boolean apart, leafy;
    private int west, north, step, row, tall;
    private float red, green, blue, seen;

    Molder(Scene scene, Looks looks) { this.scene = scene; this.looks = looks; }

    private Kind kind(int id) {
        if (id >= kinds.length) kinds = Arrays.copyOf(kinds, Math.max(id + 1, kinds.length * 2));
        var known = kinds[id];
        if (known != null) return known;
        var look = looks.of(id);
        var means = new Mean[6];
        if (!look.empty()) for (int d = 1; d < 6; d++) means[d] = mean(look, d);
        // Snow and carpets only change the colour of what is below them.
        boolean high = false;
        if (look.parts() != null) for (var q : look.parts()) high |= q.ny() > 0.9F && q.far() > 0.3F;
        boolean fills = look.solid() || look.faces() != null || look.wet() || high && covers(means[1]) > 0.7F;
        return kinds[id] = new Kind(look, fills && !look.empty(), Looks.leaf(look), means);
    }
    /** Whether this is a leaf that fades up close. */
    private boolean fades(Kind kind, int x, int y, int z) { return apart && kind.leaf && !SmallTrees.at(west + x, y, north + z); }
    private static float covers(Mean mean) { float open = 1; for (int i = 0; i < mean.count; i++) open *= 1 - mean.layers[i * 5 + 3]; return 1 - open; }
    private static Mean mean(Look look, int d) {
        var quads = look.faces() != null ? look.faces()[d] : look.parts();
        var all = new float[quads.length * 5];
        int count = 0;
        for (var q : quads) {
            float much = 1;
            if (look.faces() == null) {
                // Parts are seen at a slant, so those that look in other directions count a little too.
                float la = (float) Math.sqrt(q.ax() * q.ax() + q.ay() * q.ay() + q.az() * q.az()), lb = (float) Math.sqrt(q.bx() * q.bx() + q.by() * q.by() + q.bz() * q.bz());
                float to = q.nx() * NX[d] + q.ny() * NY[d] + q.nz() * NZ[d];
                much = (Math.max(0, to) + (q.ny() < -0.5F ? 0 : (q.ny() > 0.9F ? 0.05F : 0.2F) * (1 - Math.abs(to)))) / (la * lb);
                if (much < 0.02F) continue;
            }
            var last = q.texture().sizes()[q.texture().sizes().length - 1];
            float r = 0, g = 0, b = 0, a = 0;
            for (int p : last) { a += p >>> 24; r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
            a /= last.length * 255F;
            if (a < 0.01F) continue;
            // The colour of a tinted one is only known at its place.
            int color = q.tint() == Looks.PLAIN ? q.color() : 0xFFFFFF;
            float part = q.shade() / (last.length * 255F) / a, cover = look.solid() && count == 0 ? 1 : Math.min(1, a * much);
            int at = count++ * 5;
            all[at] = r * part * (color >> 16 & 255); all[at + 1] = g * part * (color >> 8 & 255); all[at + 2] = b * part * (color & 255); all[at + 3] = cover; all[at + 4] = q.tint();
        }
        return new Mean(all, count);
    }

    private int at(int x, int y, int z) {
        var chunk = chunks[((z >> 4) + 1) * row + (x >> 4) + 1];
        return chunk == null ? Carver.UNKNOWN : y < -64 ? Scene.FILL : chunk.at(x, y, z);
    }

    /** Null when it was stopped. */
    Carver.Piece mold(int px, int pz, int step, boolean apart, BooleanSupplier stop) {
        this.step = step;
        this.apart = apart;
        int wide = SIDE * step >> 4;
        west = px * SIDE * step;
        north = pz * SIDE * step;
        row = wide + 2;
        tall = 384 / step + 1;
        Arrays.fill(sizes, 0);
        if (chunks.length != row * row) chunks = new Scene.Chunk[row * row];
        boolean any = false;
        for (int z = -1; z <= wide; z++) for (int x = -1; x <= wide; x++) {
            int cx = (west >> 4) + x, cz = (north >> 4) + z;
            any |= (chunks[(z + 1) * row + x + 1] = scene.region(cx >> 4, cz >> 4).chunk(cx, cz)) != null;
        }
        int across = SIDE + 2, plane = across * across, low = 320, high = -64;
        if (cells.length < plane * tall) cells = new short[plane * tall];
        Arrays.fill(cells, 0, plane * tall, (short) 0);
        if (apart) {
            if (leaves.length < plane * tall) leaves = new short[plane * tall];
            Arrays.fill(leaves, 0, plane * tall, (short) 0);
        }
        if (any) for (int cz = -1; cz <= wide; cz++) for (int cx = -1; cx <= wide; cx++) {
            if (stop.getAsBoolean()) return null;
            var chunk = chunks[(cz + 1) * row + cx + 1];
            // Outside of the world, everything stays open.
            if (chunk == null) continue;
            count(chunk, cx, cz, across, plane);
        }
        // A thin wall or roof is enough for a block, and a single leaf is not.
        int least = step == 1 ? 1 : step == 2 ? 2 : step == 4 ? 10 : 48;
        if (any) for (int y = 0; y < tall - 1; y++) {
            if (stop.getAsBoolean()) return null;
            for (int z = 1; z <= SIDE; z++) for (int x = 1; x <= SIDE; x++) {
                int i = y * plane + z * across + x;
                leafy = cells[i] < least;
                if (leafy && !(apart && cells[i] + leaves[i] >= least)) continue;
                boolean made = false;
                for (int d = 1; d < 6; d++) {
                    int next = i + NY[d] * plane + NZ[d] * across + NX[d];
                    if ((leafy ? cells[next] + leaves[next] : cells[next]) < least) made |= side((x - 1) * step, y * step - 64, (z - 1) * step, d);
                }
                if (made) { low = Math.min(low, y * step - 64); high = Math.max(high, (y + 1) * step - 64); }
            }
        }
        Arrays.fill(chunks, null);
        return Carver.pack(parts, turns, sizes, low, high);
    }
    /** How many blocks fill their place in each of the larger ones. */
    private void count(Scene.Chunk chunk, int cx, int cz, int across, int plane) {
        int all = step * step * step, chunkCells = 16 / step;
        for (int sy = -4; sy < 20; sy++) {
            var section = chunk.section(sy);
            if (section == Scene.AIR) continue;
            for (int i = 0; i < 4096; i++) {
                int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4 & 15);
                if (section == Scene.FILLED) {
                    if (i >= chunkCells * chunkCells * chunkCells) break;
                    x = (cx << 4) + i % chunkCells * step; z = (cz << 4) + i / chunkCells % chunkCells * step;
                    if (x < -step || z < -step || x >= (SIDE + 1) * step || z >= (SIDE + 1) * step) continue;
                    cells[(((sy + 4) << 4) / step + i / (chunkCells * chunkCells)) * plane + (Math.floorDiv(z, step) + 1) * across + Math.floorDiv(x, step) + 1] = (short) all;
                    continue;
                }
                if ((section.air() >>> ((i >> 10) << 4 | (i >> 6 & 3) << 2 | i >> 2 & 3) & 1) != 0) { i |= 3; continue; }
                int value = section.at(i);
                var kind = value == Scene.FILL || value >> 4 == 0 ? null : kind(value >> 4);
                if (value >> 4 == 0 || kind != null && !kind.fills) continue;
                if (x < -step || z < -step || x >= (SIDE + 1) * step || z >= (SIDE + 1) * step) continue;
                (kind != null && fades(kind, x, (sy << 4) + (i >> 8), z) ? leaves : cells)[(((sy + 4) << 4) + (i >> 8)) / step * plane + (Math.floorDiv(z, step) + 1) * across + Math.floorDiv(x, step) + 1]++;
            }
        }
    }
    private final int[] colors = new int[4];
    private final float[] quarters = new float[16];
    /** One side with its four colours. */
    private boolean side(int x, int y, int z, int d) {
        int half = Math.max(1, step / 2), parts4 = step == 1 ? 1 : 4;
        float r = 0, g = 0, b = 0, all = 0;
        // What is behind other blocks only counts when there is nothing else.
        for (int pass = 0; pass < 2 && all < 0.05F; pass++) {
            r = g = b = all = 0;
            for (int part = 0; part < parts4; part++) {
                float pr = 0, pg = 0, pb = 0, much = 0;
                for (int i = 0; i < half * half; i++) {
                    look(x, y, z, d, (part & 1) * half + i % half, (part >> 1) * half + i / half, pass > 0);
                    pr += red; pg += green; pb += blue; much += seen;
                }
                quarters[part * 4] = pr; quarters[part * 4 + 1] = pg; quarters[part * 4 + 2] = pb; quarters[part * 4 + 3] = much;
                r += pr; g += pg; b += pb; all += much;
            }
        }
        if (all < 0.05F) return false;
        // Where a quarter has gaps, the mean of all shows through.
        for (int part = 0; part < parts4; part++) {
            float full = half * half, gap = Math.max(0, full - quarters[part * 4 + 3]) / all;
            colors[part] = pack((quarters[part * 4] + r * gap) / full, (quarters[part * 4 + 1] + g * gap) / full, (quarters[part * 4 + 2] + b * gap) / full);
        }
        if (parts4 == 1) colors[1] = colors[2] = colors[3] = colors[0];
        int kind = leafy ? Carver.LEAVES : Carver.SIDES + d - 1, n = sizes[kind]++, at = n * 4;
        if (parts[kind].length < at + 4) parts[kind] = Arrays.copyOf(parts[kind], parts[kind].length * 2);
        if (leafy) {
            if (turns[kind].length <= n) turns[kind] = Arrays.copyOf(turns[kind], turns[kind].length * 2);
            turns[kind][n] = y + 64;
        }
        var to = parts[kind];
        to[at] = x / step | z / step << 6 | (y + 64) / step << 12 | d << 21 | Areas.at(west + x + half, north + z + half) << 24;
        to[at + 1] = colors[0] | colors[1] << 24;
        to[at + 2] = colors[1] >>> 8 | colors[2] << 16;
        to[at + 3] = colors[2] >>> 16 | colors[3] << 8;
        return true;
    }
    private static int pack(float r, float g, float b) { return Math.clamp(Math.round(b), 0, 255) << 16 | Math.clamp(Math.round(g), 0, 255) << 8 | Math.clamp(Math.round(r), 0, 255); }

    /** What one sees from this direction in one row of blocks. The colours are for as much as was seen. */
    private void look(int x, int y, int z, int d, int a, int c, boolean hidden) {
        red = green = blue = seen = 0;
        boolean up = d == 1, alongX = d < 4;
        // The first edge runs along x or z, and the second one up, or along z for what looks up.
        int px = x + (alongX ? a : d == 5 ? step - 1 : 0), py = y + (up ? step - 1 : c), pz = z + (up ? c : alongX ? d == 3 ? step - 1 : 0 : a);
        int before = at(px + NX[d], py + NY[d], pz + NZ[d]), light = before == Carver.UNKNOWN ? 15 : before & 15, wet = 0;
        if (before == Scene.FILL || before != Carver.UNKNOWN && kind(before >> 4).look.solid()) { if (!hidden) return; light = 12; before = Carver.UNKNOWN; }
        // What lies or grows on top is a part of it.
        int from = up && before != Carver.UNKNOWN && before >> 4 != 0 && !kind(before >> 4).fills ? -1 : 0;
        if (from < 0) py++;
        for (int i = from; i < Math.max(step, 4) && seen < 0.95F; i++, px -= NX[d], py -= NY[d], pz -= NZ[d]) {
            // Behind leaves are more leaves, but not another chunk that nobody has loaded.
            if (px < -16 || pz < -16 || px >= SIDE * step + 16 || pz >= SIDE * step + 16) return;
            int value = at(px, py, pz);
            if (value == Carver.UNKNOWN) return;
            var chunk = chunks[((pz >> 4) + 1) * row + (px >> 4) + 1];
            if (value == Scene.FILL) { if (seen == 0 && hidden) add(74 * 0.5F, 60 * 0.5F, 49 * 0.5F, 1); return; }
            if (value >> 4 == 0) { light = value & 15; continue; }
            var kind = kind(value >> 4);
            // Leaves are left out of all else, and all else out of them.
            if (apart && fades(kind, px, py, pz) != leafy) { if (leafy && kind.look.solid()) return; light = value & 15; continue; }
            if (kind.look.wet() && wet++ == 0) {
                int tint = chunk.tint(Looks.WATER, px, pz), deep = 1;
                float shine = LIGHT[Math.max(light, value & 15)] * 1.15F, r = (tint >> 11 & 31) * 255 / 31F, g = (tint >> 5 & 63) * 255 / 63F, b = (tint & 31) * 255 / 31F;
                var still = looks.water.texture().sizes();
                int p = still[still.length - 1][0];
                add(r * (p >> 16 & 255) / 255 * shine, g * (p >> 8 & 255) / 255 * shine, b * (p & 255) / 255 * shine, 0.55F);
                while (deep < 30) { int below = at(px, py - deep, pz); if (below == Carver.UNKNOWN || below == Scene.FILL) { deep = 30; break; } if (!kind(below >> 4).look.wet()) break; deep++; }
                add(r * 0.50F, g * 0.55F, b * 0.62F, up ? (float) (1 - Math.exp(-0.16 * deep)) : 0.2F);
            }
            var mean = kind.means[d];
            if (mean != null) for (int k = mean.count - 1; k >= 0; k--) {
                var all = mean.layers;
                int at = k * 5, tint = (int) all[at + 4];
                float bright = LIGHT[kind.look.faces() == null ? value & 15 : light], r = all[at] * bright, g = all[at + 1] * bright, b = all[at + 2] * bright;
                if (tint != Looks.PLAIN) { int t = chunk.tint(tint, px, pz); r *= (t >> 11 & 31) / 31F; g *= (t >> 5 & 63) / 63F; b *= (t & 31) / 31F; }
                add(r, g, b, all[at + 3]);
            }
            if (!kind.look.solid()) light = value & 15;
        }
    }
    private void add(float r, float g, float b, float alpha) {
        float left = (1 - seen) * alpha;
        red += r * left; green += g * left; blue += b * left; seen += left;
    }
}