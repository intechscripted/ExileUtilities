package exiles.map;

import exiles.map.Looks.Look;
import exiles.map.Looks.Quad;
import java.util.Arrays;

/** Follows one ray for each pixel through the blocks, so everything looks as it does in the game: shapes, textures, glass, water and shade. For one thread at a time. */
final class Tracer {
    private static final int EARTH = 0x4A3C31;
    /** Colours that differ by no more than this have no edge between them that anyone could see. */
    private static final int EVEN = 20;
    /** How deep the ground is shown at the edge of what is known, and how far one can see into water. */
    private static final int CUT = 22;
    private static final double MURKY = 0.10;
    private static final float[] LIGHT = new float[16];
    static { for (int i = 0; i < 16; i++) LIGHT[i] = (float) (0.22 + 0.78 * Math.pow(0.86, 15 - i)); }

    private final Scene scene;
    private final Looks.Source looks;
    private final Quad water;
    private java.util.function.BooleanSupplier stop;
    /** How much of the leaves can be seen, from 0 to 1. When they are clear, only the first ones that a ray meets stay as a veil. */
    private float leaves = 1;
    // The chunks around the last ones, so that most steps need no lookup.
    private final long[] keys = new long[4096], regionKeys = new long[256];
    private final Scene.Chunk[] found = new Scene.Chunk[4096];
    private final Scene.Region[] regions = new Scene.Region[256];
    // The way of all rays of a picture.
    private double dx, dy, dz, startX, startZ, rightX, rightZ, downX, downZ;
    private float size;
    private boolean smooth;
    // What a ray has collected so far.
    private float red, green, blue, seen;
    private int spotX, spotZ;
    /** How far the ray is, and how far it was where most of its colour comes from. */
    private double way, deep;
    private float most;
    /** When the veil of leaves is wanted apart from what is behind it: its colour, how much it covers and how far it is. */
    private boolean apart;
    private float veilRed, veilGreen, veilBlue, veil;
    private double veilDeep;
    // The last look at a texture.
    private float r, g, b, a;

    Tracer(Scene scene, Looks.Source looks, Quad water, java.util.function.BooleanSupplier stop) {
        this.scene = scene;
        this.looks = looks;
        this.water = water;
        this.stop = stop;
    }
    /** Ready for another piece of work. */
    Tracer with(float leaves, java.util.function.BooleanSupplier stop) {
        this.leaves = leaves;
        this.stop = stop;
        return this;
    }

    private Scene.Chunk chunk(int cx, int cz) {
        int slot = (cz & 63) << 6 | cx & 63;
        long key = Scene.key(cx, cz) ^ 0x5555555555L;
        if (keys[slot] == key) return found[slot];
        var region = region(cx >> 4, cz >> 4);
        keys[slot] = key;
        return found[slot] = region == null ? null : region.chunk(cx, cz);
    }
    private Scene.Region region(int rx, int rz) {
        int slot = (rz & 15) << 4 | rx & 15;
        long key = Scene.key(rx, rz) ^ 0x5555555555L;
        if (regionKeys[slot] == key) return regions[slot];
        regionKeys[slot] = key;
        return regions[slot] = scene.region(rx, rz);
    }
    /** What this holds on to cannot be let go of by the scene. */
    private void forget() {
        Arrays.fill(keys, 0);
        Arrays.fill(regionKeys, 0);
        Arrays.fill(found, null);
        Arrays.fill(regions, null);
        scene.trim();
    }
    private void aim(View view, double density) {
        Arrays.fill(keys, 0);
        Arrays.fill(regionKeys, 0);
        double flat = Math.cos(view.tilt());
        dx = -Math.sin(view.yaw()) * flat;
        dy = -Math.sin(view.tilt());
        dz = -Math.cos(view.yaw()) * flat;
        if (Math.abs(dx) < 1e-9) dx = 1e-9;
        if (Math.abs(dz) < 1e-9) dz = 1e-9;
        // Where the ray of each pixel starts, high above everything.
        double[] corner = view.ground(0, 0, 320), right = view.ground(1024, 0, 320), down = view.ground(0, 1024, 320);
        startX = corner[0]; startZ = corner[1];
        rightX = (right[0] - corner[0]) / 1024; rightZ = (right[1] - corner[1]) / 1024;
        downX = (down[0] - corner[0]) / 1024; downZ = (down[1] - corner[1]) / 1024;
        size = (float) (view.scale() * density);
        smooth = size >= 1.9F;
    }

    /** Paints a part of the picture with one ray for each pixel. Pixels are red, green and blue, from the lowest byte up, and then the area they belong to. */
    void paint(View view, int left, int top, int width, int height, int[] out, int offset, int row) {
        aim(view, 1);
        for (int y = 0; y < height && !stop.getAsBoolean(); y++) for (int x = 0; x < width; x++) {
            follow(left + x + 0.5, top + y + 0.5);
            out[offset + y * row + x] = Areas.at(spotX, spotZ) << 24 | channel(blue) << 16 | channel(green) << 8 | channel(red);
        }
        forget();
    }
    /**
     * Paints some rows of a picture that can still be turned a little. It is three pictures below each other: the land, the leaves before it, and the depth of both.
     * A depth is from 0 at the height 320 to 65535 at the height -64, with that of the leaves in the upper half.
     */
    void layers(View view, int top, int rows, int[] out) {
        aim(view, 1);
        apart = true;
        int width = view.width(), plane = width * view.height();
        double part = -dy / 384 * 65535;
        for (int y = top; y < top + rows && !stop.getAsBoolean(); y++) for (int x = 0; x < width; x++) {
            veil = 0;
            follow(x + 0.5, y + 0.5);
            int at = y * width + x;
            out[at] = Areas.at(spotX, spotZ) << 24 | channel(blue) << 16 | channel(green) << 8 | channel(red);
            out[plane + at] = channel(veil * 255) << 24 | channel(veilBlue * veil) << 16 | channel(veilGreen * veil) << 8 | channel(veilRed * veil);
            out[2 * plane + at] = (veil > 0 ? Math.clamp((int) (veilDeep * part), 0, 65534) : 65535) << 16 | (spotX == NOWHERE ? 65535 : Math.clamp((int) (deep * part), 0, 65534));
        }
        apart = false;
        forget();
    }
    /** Smooths the edges in a picture that has one ray for each pixel. Only pixels that differ from one next to them get two more rays, beside the one they have. */
    void smooth(View view, int left, int top, int side, int[] plain, int[] out) {
        aim(view, 1.5);
        for (int y = 0; y < side && !stop.getAsBoolean(); y++) for (int x = 0; x < side; x++) {
            int at = y * side + x, p = plain[at];
            if (!(x > 0 && apart(p, plain[at - 1]) || x < side - 1 && apart(p, plain[at + 1]) || y > 0 && apart(p, plain[at - side]) || y < side - 1 && apart(p, plain[at + side]))) { out[at] = p; continue; }
            // Every other pixel looks along the other diagonal.
            double across = (x + y & 1) == 0 ? 0.28 : -0.28;
            follow(left + x + 0.5 - across, top + y + 0.22);
            float sr = red, sg = green, sb = blue;
            follow(left + x + 0.5 + across, top + y + 0.78);
            out[at] = p & 0xFF000000 | channel((sb + blue + (p >> 16 & 255)) / 3) << 16 | channel((sg + green + (p >> 8 & 255)) / 3) << 8 | channel((sr + red + (p & 255)) / 3);
        }
        forget();
    }
    private static boolean apart(int a, int b) { return Math.abs((a & 255) - (b & 255)) > EVEN || Math.abs((a >> 8 & 255) - (b >> 8 & 255)) > EVEN || Math.abs((a >> 16 & 255) - (b >> 16 & 255)) > EVEN; }
    private static final int NOWHERE = 1 << 20;
    private void follow(double px, double py) {
        spotX = spotZ = NOWHERE;
        trace(startX + px * rightX + py * downX, 320, startZ + px * rightZ + py * downZ);
        if (seen < 1) add(World.OUTSIDE & 255, World.OUTSIDE >> 8 & 255, World.OUTSIDE >> 16 & 255, 1);
    }
    private static int channel(float v) { return v <= 0 ? 0 : v >= 255 ? 255 : (int) (v + 0.5F); }
    /** The same in this column of blocks. The last one that the ray reaches tells where the pixel is. */
    private void add(float cr, float cg, float cb, float alpha, int x, int z) {
        spotX = x;
        spotZ = z;
        add(cr, cg, cb, alpha);
    }
    /** Behind everything that the ray went through before. */
    private void add(float cr, float cg, float cb, float alpha) {
        float left = (1 - seen) * alpha;
        if (left > most) { most = left; deep = way; }
        red += cr * left;
        green += cg * left;
        blue += cb * left;
        seen = seen + left > 0.97F ? 1 : seen + left;
    }

    /** The first leaves on the way of a ray. */
    private void veil(float cr, float cg, float cb, float alpha) {
        if (!apart) { add(cr, cg, cb, alpha); return; }
        veilRed = cr; veilGreen = cg; veilBlue = cb;
        veil = (1 - seen) * alpha;
        veilDeep = way;
    }

    private static int floor(double v) { int i = (int) v; return i > v ? i - 1 : i; }

    private void trace(double ox, double oy, double oz) {
        red = green = blue = seen = most = 0;
        way = deep = 0;
        double dx = this.dx, dy = this.dy, dz = this.dz, ix = 1 / dx, iy = 1 / dy, iz = 1 / dz, t = 0, wetSince = 0;
        int x = floor(ox), y = floor(oy) - 1, z = floor(oz), axis = 1, light = 15;
        boolean unknown = false, wet = false, veiled = false;
        Look before = Looks.NOTHING;
        while (y >= -64) {
            int lowX, lowY, lowZ, highX, highZ, part = 16;
            // Most of the way leads through the air, over whole regions at once.
            var region = region(x >> 8, z >> 8);
            int high = region == null ? Integer.MIN_VALUE : region.high;
            var chunk = y >= high ? null : chunk(x >> 4, z >> 4);
            Scene.Section section = null;
            if (y >= high) { part = 256; unknown = high < -64; before = Looks.NOTHING; wet = false; light = 15; }
            else if (chunk == null) { unknown = true; before = Looks.NOTHING; wet = false; light = 15; }
            else if (y < chunk.highest()) {
                section = chunk.section(y >> 4);
                if (section == Scene.AIR) { section = null; unknown = false; before = Looks.NOTHING; light = 15; }
            } else { unknown = false; before = Looks.NOTHING; light = 15; }
            if (section == null) {
                // Nothing to see in this part, so go straight to its end.
                lowX = x & -part; lowZ = z & -part; highX = lowX + part; highZ = lowZ + part;
                lowY = part == 256 ? Math.max(high, -64) : chunk == null ? -64 : y >= chunk.highest() ? chunk.highest() : y & ~15;
                double tx = ((dx > 0 ? highX : lowX) - ox) * ix, ty = (lowY - oy) * iy, tz = ((dz > 0 ? highZ : lowZ) - oz) * iz;
                if (tx < ty && tx < tz) {
                    t = tx; axis = 0;
                    x = dx > 0 ? highX : lowX - 1;
                    y = Math.max(lowY, Math.min(y, floor(oy + dy * t)));
                    z = Math.clamp(floor(oz + dz * t), lowZ, highZ - 1);
                } else if (tz < ty) {
                    t = tz; axis = 2;
                    z = dz > 0 ? highZ : lowZ - 1;
                    y = Math.max(lowY, Math.min(y, floor(oy + dy * t)));
                    x = Math.clamp(floor(ox + dx * t), lowX, highX - 1);
                } else {
                    t = ty; axis = 1;
                    y = lowY - 1;
                    x = Math.clamp(floor(ox + dx * t), lowX, highX - 1);
                    z = Math.clamp(floor(oz + dz * t), lowZ, highZ - 1);
                }
                continue;
            }
            // One block after the other, until the end of this section.
            int cx = x >> 4, cy = y >> 4, cz = z >> 4;
            double nextX = ((dx > 0 ? x + 1 : x) - ox) * ix, nextY = (y - oy) * iy, nextZ = ((dz > 0 ? z + 1 : z) - oz) * iz;
            do {
                if ((section.air() >>> ((y >> 2 & 3) << 4 | (z >> 2 & 3) << 2 | x >> 2 & 3) & 1) != 0 && !unknown && !wet) {
                    // Four blocks of air in each direction are one step. The light in the last one falls on what comes next.
                    lowX = x & -4; lowY = y & -4; lowZ = z & -4;
                    double tx = ((dx > 0 ? lowX + 4 : lowX) - ox) * ix, ty = (lowY - oy) * iy, tz = ((dz > 0 ? lowZ + 4 : lowZ) - oz) * iz;
                    int lastX, lastY, lastZ;
                    if (tx < ty && tx < tz) {
                        t = tx; axis = 0;
                        lastX = dx > 0 ? lowX + 3 : lowX; x = dx > 0 ? lowX + 4 : lowX - 1;
                        lastY = y = Math.max(lowY, Math.min(y, floor(oy + dy * t)));
                        lastZ = z = Math.clamp(floor(oz + dz * t), lowZ, lowZ + 3);
                    } else if (tz < ty) {
                        t = tz; axis = 2;
                        lastZ = dz > 0 ? lowZ + 3 : lowZ; z = dz > 0 ? lowZ + 4 : lowZ - 1;
                        lastY = y = Math.max(lowY, Math.min(y, floor(oy + dy * t)));
                        lastX = x = Math.clamp(floor(ox + dx * t), lowX, lowX + 3);
                    } else {
                        t = ty; axis = 1;
                        lastY = lowY; y = lowY - 1;
                        lastX = x = Math.clamp(floor(ox + dx * t), lowX, lowX + 3);
                        lastZ = z = Math.clamp(floor(oz + dz * t), lowZ, lowZ + 3);
                    }
                    light = section.at((lastY & 15) << 8 | (lastZ & 15) << 4 | lastX & 15) & 15;
                    before = Looks.NOTHING;
                    nextX = ((dx > 0 ? x + 1 : x) - ox) * ix; nextY = (y - oy) * iy; nextZ = ((dz > 0 ? z + 1 : z) - oz) * iz;
                    continue;
                }
                int value = section.at((y & 15) << 8 | (z & 15) << 4 | x & 15);
                way = t;
                // Caves below the edge of what is known are not cut open.
                if (unknown && chunk.top()[(z & 15) << 4 | x & 15] - y > CUT) return;
                if (value == Scene.FILL) {
                    int deep = chunk.top()[(z & 15) << 4 | x & 15] - y;
                    if (wet) murk(chunk, x, z, 99);
                    float dim = unknown ? (1 - 0.6F * deep / CUT) * (axis == 0 ? 0.75F : 1) * ((y & 1) == 0 ? 1 : 0.93F) : 0.22F;
                    add((EARTH >> 16) * dim, (EARTH >> 8 & 255) * dim, (EARTH & 255) * dim, 1, x, z);
                    seen = 1;
                    return;
                }
                var look = value >> 4 == 0 ? Looks.NOTHING : looks.of(value >> 4);
                boolean nowWet = look.wet();
                double hx = ox + dx * t, hy = oy + dy * t, hz = oz + dz * t;
                if (wet && (!nowWet || look.parts() != null && look.parts().length > 0)) { murk(chunk, x, z, t - wetSince); wetSince = t; }
                if (nowWet && !wet) {
                    wetSince = t;
                    sample(water, (float) (hx - x), 1, (float) (hz - z), chunk, x, z);
                    float shine = LIGHT[Math.max(light, value & 15)] * 1.15F;
                    add(r * shine, g * shine, b * shine, 0.55F, x, z);
                }
                boolean leaf = leaves < 1 && !look.empty() && fades(look, chunk, x, y, z);
                if (leaf && veiled) {
                    // The rest of the tree is not drawn again, or it would be as thick as before.
                } else if (look.solid() || look.faces() != null) {
                    if (!look.clear() || look.block() != before.block()) {
                        int face = axis == 1 ? 1 : axis == 2 ? dz > 0 ? 2 : 3 : dx > 0 ? 4 : 5;
                        float bright = smooth && look.solid() ? around(x, y, z, axis, hx, hy, hz, light) : LIGHT[light];
                        float fr = 0, fg = 0, fb = 0, fa = 0;
                        for (var quad : look.faces()[face]) {
                            sample(quad, (float) (hx - x), (float) (hy - y), (float) (hz - z), chunk, x, z);
                            float shade = quad.shade();
                            fr = r * shade + fr * (1 - a); fg = g * shade + fg * (1 - a); fb = b * shade + fb * (1 - a); fa = a + fa * (1 - a);
                        }
                        if (look.solid()) fa = 1;
                        if (fa > 0.02F) {
                            if (leaf) { veiled = true; veil(fr / fa * bright, fg / fa * bright, fb / fa * bright, fa * leaves); }
                            else add(fr / fa * bright, fg / fa * bright, fb / fa * bright, fa, x, z);
                            if (seen >= 1) return;
                        }
                    }
                } else if (look.parts().length > 0 && parts(look, chunk, x, y, z, hx, hy, hz, LIGHT[value & 15], leaf ? leaves : 1)) {
                    veiled |= leaf;
                    if (seen >= 1) return;
                }
                if (wet && nowWet && t - wetSince > 30) { murk(chunk, x, z, 99); return; }
                before = look;
                wet = nowWet;
                unknown = false;
                if (!look.solid()) light = value & 15;
                if (nextX < nextY && nextX < nextZ) { t = nextX; axis = 0; if (dx > 0) { x++; nextX += ix; } else { x--; nextX -= ix; } }
                else if (nextZ < nextY) { t = nextZ; axis = 2; if (dz > 0) { z++; nextZ += iz; } else { z--; nextZ -= iz; } }
                else { t = nextY; axis = 1; y--; nextY -= iy; }
            } while (x >> 4 == cx && y >> 4 == cy && z >> 4 == cz);
        }
    }

    /** Leaves get clear up close, and so does what grows on them. A tall plant is two blocks high. */
    private boolean fades(Look look, Scene.Chunk chunk, int x, int y, int z) {
        for (int i = 0; i < 2 && Looks.growth(look); i++) {
            int value = chunk.at(x, --y, z);
            look = value >> 4 <= 0 ? Looks.NOTHING : looks.of(value >> 4);
        }
        return Looks.leaf(look) && !SmallTrees.at(x, y, z);
    }
    /** The deeper the water, the less of what is in it can be seen. */
    private void murk(Scene.Chunk chunk, int x, int z, double way) {
        int tint = chunk.tint(Looks.WATER, x, z);
        add((tint >> 11 & 31) * 255 / 31F * 0.50F, (tint >> 5 & 63) * 255 / 63F * 0.55F, (tint & 31) * 255 / 31F * 0.62F, way > 60 ? 1 : (float) (1 - Math.exp(-MURKY * way)), x, z);
    }

    /** Light that runs smoothly from block to block, with darker corners, as in the game. */
    private float around(int x, int y, int z, int axis, double hx, double hy, double hz, int light) {
        float self = LIGHT[light], u, v, one, two, both;
        int fx = x, fy = y, fz = z;
        if (axis == 0) {
            fx += dx > 0 ? -1 : 1;
            u = (float) (hz - z); v = (float) (hy - y);
            int su = u < 0.5F ? -1 : 1, sv = v < 0.5F ? -1 : 1;
            one = lit(fx, fy, fz + su, self); two = lit(fx, fy + sv, fz, self); both = lit(fx, fy + sv, fz + su, self);
        } else if (axis == 1) {
            fy++;
            u = (float) (hx - x); v = (float) (hz - z);
            int su = u < 0.5F ? -1 : 1, sv = v < 0.5F ? -1 : 1;
            one = lit(fx + su, fy, fz, self); two = lit(fx, fy, fz + sv, self); both = lit(fx + su, fy, fz + sv, self);
        } else {
            fz += dz > 0 ? -1 : 1;
            u = (float) (hx - x); v = (float) (hy - y);
            int su = u < 0.5F ? -1 : 1, sv = v < 0.5F ? -1 : 1;
            one = lit(fx + su, fy, fz, self); two = lit(fx, fy + sv, fz, self); both = lit(fx + su, fy + sv, fz, self);
        }
        u = Math.abs(u - 0.5F);
        v = Math.abs(v - 0.5F);
        return (self * (1 - u) + one * u) * (1 - v) + (two * (1 - u) + both * u) * v;
    }
    private float lit(int x, int y, int z, float self) {
        var chunk = chunk(x >> 4, z >> 4);
        if (chunk == null) return self;
        int value = chunk.at(x, y, z);
        return value == Scene.FILL || value >> 4 != 0 && looks.of(value >> 4).solid() ? self * 0.55F : LIGHT[value & 15];
    }

    /** The nearest part of a block that is not full, such as stairs, fences and plants. */
    private boolean parts(Look look, Scene.Chunk chunk, int x, int y, int z, double hx, double hy, double hz, float bright, float much) {
        float lx = (float) (hx - x), ly = (float) (hy - y), lz = (float) (hz - z), ex = (float) dx, ey = (float) dy, ez = (float) dz, best = 9, br = 0, bg = 0, bb = 0, ba = 0;
        for (var q : look.parts()) {
            float toward = q.nx() * ex + q.ny() * ey + q.nz() * ez;
            if (toward > -1e-5F) continue;
            float way = (q.far() - q.nx() * lx - q.ny() * ly - q.nz() * lz) / toward;
            if (way < -1e-3F || way > best + 1e-4F) continue;
            float px = lx + ex * way, py = ly + ey * way, pz = lz + ez * way, rx = px - q.x(), ry = py - q.y(), rz = pz - q.z();
            float s = rx * q.ax() + ry * q.ay() + rz * q.az(), t = rx * q.bx() + ry * q.by() + rz * q.bz();
            if (s < -1e-3F || s > 1.001F || t < -1e-3F || t > 1.001F) continue;
            sample(q, px, py, pz, chunk, x, z);
            if (a < 0.1F) continue;
            float shade = q.shade();
            // A second layer lies on the same spot, such as a coloured pattern.
            boolean over = way > best - 1e-4F;
            float rest = over ? 1 - a : 0;
            br = r * shade + br * rest; bg = g * shade + bg * rest; bb = b * shade + bb * rest; ba = a + ba * rest;
            best = way;
        }
        if (ba < 0.02F) return false;
        if (much < 1) veil(br / ba * bright, bg / ba * bright, bb / ba * bright, ba * much);
        else add(br / ba * bright, bg / ba * bright, bb / ba * bright, ba, x, z);
        return true;
    }

    private void sample(Quad q, float px, float py, float pz, Scene.Chunk chunk, int x, int z) {
        float rx = px - q.x(), ry = py - q.y(), rz = pz - q.z(), s = rx * q.ax() + ry * q.ay() + rz * q.az(), t = rx * q.bx() + ry * q.by() + rz * q.bz();
        var texture = q.texture();
        int level = 0, width = texture.width(), height = texture.height();
        for (float fine = width / size; fine > 1.5F && level < texture.sizes().length - 1; fine /= 2) { level++; width >>= 1; height >>= 1; }
        int u = Math.clamp((int) ((q.u() + s * q.ua() + t * q.ub()) * width), 0, width - 1), v = Math.clamp((int) ((q.v() + s * q.va() + t * q.vb()) * height), 0, height - 1);
        int p = texture.sizes()[level][v * width + u];
        a = (p >>> 24) / 255F;
        r = p >> 16 & 255;
        g = p >> 8 & 255;
        b = p & 255;
        if (q.tint() == Looks.PLAIN) {
            int c = q.color();
            if (c != 0xFFFFFF) { r *= (c >> 16 & 255) / 255F; g *= (c >> 8 & 255) / 255F; b *= (c & 255) / 255F; }
        } else {
            int c = chunk.tint(q.tint(), x, z);
            r *= (c >> 11 & 31) / 31F; g *= (c >> 5 & 63) / 63F; b *= (c & 31) / 31F;
        }
    }
}
