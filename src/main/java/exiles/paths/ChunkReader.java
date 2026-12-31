package exiles.paths;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Hands out loaded chunks that are new or changed, nearest first and only a few in each tick. */
public final class ChunkReader {
    @FunctionalInterface public interface Reader { void read(LevelChunk chunk); }
    private static final List<ChunkReader> ALL = new ArrayList<>();
    static {
        // A chunk may also arrive again with other blocks.
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> { for (var r : ALL) if (world == r.level) { r.fresh.remove(Route.chunk(chunk.getPos().x(), chunk.getPos().z())); r.unread = true; } });
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> { for (var r : ALL) if (world == r.level) r.fresh.remove(Route.chunk(chunk.getPos().x(), chunk.getPos().z())); });
    }
    /** Loaded chunks that were read since they arrived. */
    private final LongOpenHashSet fresh = new LongOpenHashSet();
    /** Loaded chunks where a block changed since then. */
    private final LongOpenHashSet changed = new LongOpenHashSet();
    private ClientLevel level;
    private boolean unread;
    private int chunkX, chunkZ, ticks;

    public ChunkReader() { ALL.add(this); }

    /** The server changed a block. */
    public static void blockChanged(ClientLevel world, int x, int z) { for (var r : ALL) if (world == r.level) r.changed.add(Route.chunk(x >> 4, z >> 4)); }

    /** Null stops it. */
    public void start(ClientLevel next) {
        level = next;
        again();
    }
    /** Reads everything once more. */
    public void again() {
        fresh.clear();
        changed.clear();
        unread = true;
    }

    /** Call once in each tick, with a limit in nanoseconds and in chunks around the player. */
    public void read(Minecraft mc, long time, int range, Reader reader) {
        // At most once a second, however many blocks change.
        if (++ticks % 20 == 0 && !changed.isEmpty()) {
            fresh.removeAll(changed);
            changed.clear();
            unread = true;
        }
        int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
        if (cx != chunkX || cz != chunkZ) { chunkX = cx; chunkZ = cz; unread = true; }
        if (!unread) return;
        long end = System.nanoTime() + time;
        range = Math.min(range, mc.options.getEffectiveRenderDistance() + 2);
        for (int r = 0; r <= range; r++)
            for (int dz = -r; dz <= r; dz++)
                for (int dx = -r; dx <= r; dx += Math.abs(dz) == r ? 1 : Math.max(1, 2 * r)) {
                    long key = Route.chunk(cx + dx, cz + dz);
                    if (fresh.contains(key)) continue;
                    var chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    fresh.add(key);
                    reader.read(chunk);
                    if (System.nanoTime() > end) return;
                }
        unread = false;
    }
}
