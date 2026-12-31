package exiles.paths;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import static exiles.paths.GroundChunk.*;

/** Finds a way on foot over the known ground. Where that ends before the destination, it finds the best way to the edge. */
final class PathFinder {
    interface Ground {
        /** Null where the player has not been. */
        GroundChunk chunk(int cx, int cz);
    }
    enum End { ARRIVES, UNKNOWN_AHEAD, BLOCKED }
    /** One place on the way, in the middle of a column. The height is in half blocks. */
    record Step(int x, int z, int height, boolean water) {}
    record Result(Step[] steps, End end) {}

    /** The most places to look at, which takes about a second. */
    private static final int MOST = 700_000;
    /** Jump up 1 block. Fall 3 without harm, or further into water. */
    private static final int JUMP = 2, FALL = 6, DIVE = 60;
    private static final int[] DX = {1, 0, -1, 0}, DZ = {0, 1, 0, -1};
    private static final float DIAGONAL = 1.4142135F, EAGER = 1.2F;

    private final Ground ground;
    private final Long2ObjectOpenHashMap<GroundChunk> seen = new Long2ObjectOpenHashMap<>();
    private long lastKey = Long.MIN_VALUE;
    private GroundChunk last;

    private final Long2IntOpenHashMap ids = new Long2IntOpenHashMap();
    private int[] px = new int[4096], pz = new int[4096], spots = new int[4096], from = new int[4096];
    private float[] cost = new float[4096];
    private boolean[] done = new boolean[4096];
    private int count;
    private int[] heap = new int[4096];
    private float[] rank = new float[4096];
    private int waiting;
    private int goalX, goalZ, goalHeight;

    PathFinder(Ground ground) {
        this.ground = ground;
        ids.defaultReturnValue(-1);
    }

    GroundChunk chunkAt(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        if (key == lastKey) return last;
        if (!seen.containsKey(key)) seen.put(key, ground.chunk(cx, cz));
        lastKey = key;
        return last = seen.get(key);
    }

    /** The heights are in half blocks from the bottom of the world. Null when there is nowhere to start from. */
    Result find(int x, int height, int z, int toX, int toHeight, int toZ) {
        // In leaves, on a fence or over an edge, the next floor straight down may be far below the player's feet.
        int spot = -1, startX = x, startZ = z, near = Integer.MAX_VALUE;
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int found = below(x + dx, z + dz, height + 1);
            if (found < 0) continue;
            int off = dx * dx + dz * dz + Math.max(0, Math.abs(floor(chunkAt(x + dx, z + dz).spot(found)) - height) - JUMP);
            if (off >= near) continue;
            near = off; spot = found; startX = x + dx; startZ = z + dz;
        }
        if (spot < 0) return null;
        int start = visit(startX, startZ, spot, 0, -1);
        goalX = toX;
        goalZ = toZ;
        goalHeight = toHeight;
        boolean known = chunkAt(toX, toZ) != null;
        if (known) goalHeight = nearestFloor(toX, toZ, toHeight);
        push(start, EAGER * guess(start));

        int edge = -1, nearest = start, looked = 0;
        float edgeCost = Float.MAX_VALUE, nearestGuess = guess(start);
        while (waiting > 0 && looked < MOST) {
            float best = rank[0];
            if (!known && best >= edgeCost) break;
            int at = pop();
            if (done[at]) continue;
            done[at] = true;
            looked++;
            float left = guess(at);
            if (left < nearestGuess) { nearestGuess = left; nearest = at; }
            if (known && Math.abs(px[at] - goalX) <= 1 && Math.abs(pz[at] - goalZ) <= 1 && Math.abs(floor(spots[at]) - goalHeight) <= 4) return result(at, End.ARRIVES);
            if (expand(at) && cost[at] + 1.5F * left < edgeCost) { edgeCost = cost[at] + 1.5F * left; edge = at; }
        }
        // Close to the destination, a wall or a fence is in the way. Further off, there may be a way around that is not known yet.
        if (edge >= 0 && (!known || edgeCost < cost[nearest] + 6 * nearestGuess + 30)) return result(edge, End.UNKNOWN_AHEAD);
        return result(nearest, End.BLOCKED);
    }

    /** The highest floor at or below this height, or the lowest above it, as an index in its chunk. */
    private int below(int x, int z, int height) {
        var chunk = chunkAt(x, z);
        if (chunk == null) return -1;
        int first = chunk.first(x, z), end = chunk.end(x, z), found = -1;
        for (int i = first; i < end && floor(chunk.spot(i)) <= height; i++) found = i;
        return found < 0 && first < end && floor(chunk.spot(first)) <= height + TALL ? first : found;
    }
    /** A marker may be a little off, or inside of a block. */
    private int nearestFloor(int x, int z, int height) {
        int best = height, off = Integer.MAX_VALUE;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var chunk = chunkAt(x + dx, z + dz);
            if (chunk == null) continue;
            for (int i = chunk.first(x + dx, z + dz); i < chunk.end(x + dx, z + dz); i++) {
                int floor = floor(chunk.spot(i)), away = Math.abs(floor - height) * 4 + Math.abs(dx) + Math.abs(dz);
                if (away < off) { off = away; best = floor; }
            }
        }
        return best;
    }

    private float guess(int at) {
        int dx = Math.abs(px[at] - goalX), dz = Math.abs(pz[at] - goalZ);
        return Math.max(dx, dz) + (DIAGONAL - 1) * Math.min(dx, dz) + 0.15F * Math.abs(floor(spots[at]) - goalHeight);
    }

    /** What it takes to walk from one floor to the next column's, or -1. */
    static float move(int a, int b) {
        int fa = floor(a), fb = floor(b), up = fb - fa;
        if (Math.min(ceiling(a), ceiling(b)) - Math.max(fa, fb) < (water(a) && water(b) ? TALL - 1 : TALL)) return -1;
        float cost;
        // Nobody can jump out of deep water onto a block above the surface.
        if (up <= (water(a) ? 1 : JUMP) && (up >= -FALL || water(b) && up >= -DIVE)) cost = up > 1 ? 1.6F : up < -1 ? 1 - 0.15F * Math.max(up, -FALL) : 1;
        else if (up > 0 && climb(a) > 0 && fb <= climb(a) + 1) cost = 1 + 0.7F * up;
        else if (up < 0 && climb(b) > 0 && fa <= climb(b) + 1) cost = 1 - 0.5F * up;
        else return -1;
        return water(b) ? cost + 2 : cost;
    }
    private static boolean level(int a, int b) {
        return Math.abs(floor(a) - floor(b)) <= 1 && Math.min(ceiling(a), ceiling(b)) - Math.max(floor(a), floor(b)) >= TALL;
    }

    /** Returns whether unknown ground begins here. */
    private boolean expand(int at) {
        int x = px[at], z = pz[at], spot = spots[at], open = 0;
        float so = cost[at];
        boolean unknown = false;
        for (int d = 0; d < 4; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            var chunk = chunkAt(nx, nz);
            if (chunk == null) { unknown = true; continue; }
            boolean moved = false, gap = false;
            for (int i = chunk.first(nx, nz); i < chunk.end(nx, nz); i++) {
                int next = chunk.spot(i);
                if (level(spot, next)) open |= 1 << d;
                float more = move(spot, next);
                if (more >= 0) { moved = true; add(nx, nz, i, next, so + more, at); }
                else if (floor(next) < floor(spot) && ceiling(next) >= floor(spot) + TALL + 1) gap = true;
            }
            if (!moved && gap && !water(spot) && ceiling(spot) >= floor(spot) + TALL + 1) jump(at, nx + DX[d], nz + DZ[d], so);
        }
        for (int d = 0; d < 4; d++) {
            int e = d + 1 & 3;
            if ((open >> d & open >> e & 1) == 0) continue;
            int nx = x + DX[d] + DX[e], nz = z + DZ[d] + DZ[e];
            var chunk = chunkAt(nx, nz);
            if (chunk == null) { unknown = true; continue; }
            for (int i = chunk.first(nx, nz); i < chunk.end(nx, nz); i++) {
                int next = chunk.spot(i);
                if (level(spot, next)) add(nx, nz, i, next, so + (water(next) ? DIAGONAL * 3 : DIAGONAL), at);
            }
        }
        return unknown;
    }
    /** Over a hole of one block. */
    private void jump(int at, int x, int z, float so) {
        var chunk = chunkAt(x, z);
        if (chunk == null) return;
        for (int i = chunk.first(x, z); i < chunk.end(x, z); i++) {
            int next = chunk.spot(i), up = floor(next) - floor(spots[at]);
            if (up <= 0 && up >= -2 && !water(next) && ceiling(next) >= floor(spots[at]) + TALL + 1) add(x, z, i, next, so + 5, at);
        }
    }

    private int visit(int x, int z, int index, float so, int before) {
        if (count == px.length) {
            int more = count * 2;
            px = Arrays.copyOf(px, more); pz = Arrays.copyOf(pz, more); spots = Arrays.copyOf(spots, more);
            from = Arrays.copyOf(from, more); cost = Arrays.copyOf(cost, more); done = Arrays.copyOf(done, more);
        }
        var chunk = chunkAt(x, z);
        ids.put(id(x, z, index - chunk.first(x, z)), count);
        px[count] = x; pz[count] = z; spots[count] = chunk.spot(index); from[count] = before; cost[count] = so;
        return count++;
    }
    private static long id(int x, int z, int floor) { return (x + 0x2000000L) << 34 | (z + 0x2000000L) << 8 | floor; }
    private void add(int x, int z, int index, int spot, float so, int before) {
        int at = ids.get(id(x, z, index - chunkAt(x, z).first(x, z)));
        if (at < 0) at = visit(x, z, index, so, before);
        else if (done[at] || so >= cost[at]) return;
        else { cost[at] = so; from[at] = before; }
        push(at, so + EAGER * guess(at));
    }

    private void push(int at, float key) {
        if (waiting == heap.length) { heap = Arrays.copyOf(heap, waiting * 2); rank = Arrays.copyOf(rank, waiting * 2); }
        int i = waiting++;
        while (i > 0) {
            int up = i - 1 >> 1;
            if (rank[up] <= key) break;
            heap[i] = heap[up]; rank[i] = rank[up];
            i = up;
        }
        heap[i] = at; rank[i] = key;
    }
    private int pop() {
        int top = heap[0], at = heap[--waiting];
        float key = rank[waiting];
        int i = 0;
        for (int child; (child = 2 * i + 1) < waiting; i = child) {
            if (child + 1 < waiting && rank[child + 1] < rank[child]) child++;
            if (rank[child] >= key) break;
            heap[i] = heap[child]; rank[i] = rank[child];
        }
        heap[i] = at; rank[i] = key;
        return top;
    }

    private Result result(int at, End end) {
        int length = 0;
        for (int i = at; i >= 0; i = from[i]) length++;
        var steps = new Step[length];
        for (int i = at; i >= 0; i = from[i]) steps[--length] = new Step(px[i], pz[i], floor(spots[i]), water(spots[i]));
        return new Result(steps, end);
    }
}
