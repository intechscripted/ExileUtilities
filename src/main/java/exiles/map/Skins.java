package exiles.map;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import exiles.map.Looks.Texture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/** The textures of the blocks on one large picture on the graphics card, with their smaller versions. Any thread may ask for a place. */
final class Skins {
    private static final int SIDE = 2048, LEVELS = 5, LARGE = 64;

    /** Where a texture is, in steps of 16 pixels, and its size as a power of two. Nothing can be seen through a full one. */
    record Skin(int x, int y, int size, boolean full) {
        /** In 16 bits. */
        int code() { return x | y << 7 | size - 4 << 14; }
    }
    private record Fresh(Skin skin, int[][] sizes) {}

    private final Map<Texture, Skin> all = new IdentityHashMap<>();
    private final ConcurrentLinkedQueue<Fresh> fresh = new ConcurrentLinkedQueue<>();
    /** The next free place for textures of 16, 32 and 64 pixels, inside of a square of 64, and how many of these squares are taken. */
    private final int[] square = {-1, -1, -1}, inside = new int[3];
    private int taken;
    final Skin white;
    private GpuTexture texture;
    private GpuTextureView view;

    Skins() {
        var pixels = new int[256];
        java.util.Arrays.fill(pixels, -1);
        white = place(new int[][]{pixels}, 16, true);
    }

    /** The tints of water, of which there are only a few. Another one gets the number of the most similar one. */
    private final int[] waters = new int[8];
    private int kinds;
    synchronized int water(int tint) {
        int best = 0, least = 1 << 20;
        for (int i = 0; i < kinds; i++) {
            int far = Math.abs((waters[i] >> 11 & 31) - (tint >> 11 & 31)) + Math.abs((waters[i] >> 5 & 63) - (tint >> 5 & 63)) + Math.abs((waters[i] & 31) - (tint & 31));
            if (far < least) { least = far; best = i; }
        }
        if (least == 0 || kinds == waters.length) return best;
        waters[kinds] = tint;
        return kinds++;
    }
    synchronized int[] waters() { return waters.clone(); }

    synchronized Skin of(Texture texture) { return all.computeIfAbsent(texture, this::add); }
    private Skin add(Texture t) {
        int side = Math.clamp(Integer.highestOneBit(Math.max(t.width(), t.height()) * 2 - 1), 16, LARGE), from = 0, w = t.width(), h = t.height();
        while (Math.max(w, h) > LARGE && from < t.sizes().length - 1) { from++; w >>= 1; h >>= 1; }
        int[] given = t.sizes()[from], first = given;
        if (w != side || h != side) {
            first = new int[side * side];
            for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) first[y * side + x] = given[y * h / side * w + x * w / side];
        }
        boolean full = true;
        for (int p : first) full &= p >>> 24 == 255;
        return place(new int[][]{first}, side, full);
    }
    private Skin place(int[][] first, int side, boolean full) {
        int kind = Integer.numberOfTrailingZeros(side) - 4, across = LARGE / side;
        if (square[kind] < 0 || inside[kind] == across * across) {
            // There is room for thousands of them. Without any left, a plain colour has to do.
            if (taken == (SIDE / LARGE) * (SIDE / LARGE)) return white;
            square[kind] = taken++;
            inside[kind] = 0;
        }
        int at = inside[kind]++, x = square[kind] % (SIDE / LARGE) * LARGE + at % across * side, y = square[kind] / (SIDE / LARGE) * LARGE + at / across * side;
        var sizes = new int[LEVELS][];
        sizes[0] = first[0];
        for (int level = 1, s = side; level < LEVELS; level++) {
            int half = s / 2;
            var next = new int[half * half];
            for (int v = 0; v < half; v++) for (int u = 0; u < half; u++) {
                int i = 2 * v * s + 2 * u, a = 0, r = 0, g = 0, b = 0;
                for (int k = 0; k < 4; k++) { int p = sizes[level - 1][i + (k & 1) + (k >> 1) * s]; a += p >>> 24; r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
                next[v * half + u] = (a + 2) / 4 << 24 | (r + 2) / 4 << 16 | (g + 2) / 4 << 8 | (b + 2) / 4;
            }
            sizes[level] = next;
            s = half;
        }
        var skin = new Skin(x / 16, y / 16, kind + 4, full);
        fresh.add(new Fresh(skin, sizes));
        return skin;
    }

    /** With everything that was asked for so far. For the render thread. */
    GpuTextureView view() {
        var device = RenderSystem.getDevice();
        if (texture == null) {
            texture = device.createTexture(() -> "ExileUtilities map textures", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, SIDE, SIDE, 1, LEVELS);
            view = device.createTextureView(texture);
        }
        for (Fresh next; (next = fresh.poll()) != null; ) for (int level = 0; level < LEVELS; level++) {
            int side = 1 << next.skin.size >> level;
            var pixels = ByteBuffer.allocateDirect(side * side * 4).order(ByteOrder.nativeOrder());
            for (int p : next.sizes[level]) pixels.putInt(p & 0xFF00FF00 | p >> 16 & 255 | (p & 255) << 16);
            device.createCommandEncoder().writeToTexture(texture, pixels.flip(), level, 0, next.skin.x * 16 >> level, next.skin.y * 16 >> level, side, side);
        }
        return view;
    }
    void close() {
        if (view != null) view.close();
        if (texture != null) texture.close();
        view = null;
        texture = null;
    }
}