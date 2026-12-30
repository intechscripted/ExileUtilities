package exiles.paths;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The ground that the player has seen, kept between sessions in small files of 16 by 16 chunks.
 * The game adds chunks on its own thread. Only the path thread touches the files.
 */
final class GroundBook implements PathFinder.Ground {
    private static final int MAGIC = 0x45554731, KEEP = 24;
    private static final class Region {
        final GroundChunk[] chunks = new GroundChunk[256];
        boolean read, changed;
        long used;
    }
    private final Path folder;
    private final int minY;
    private final ConcurrentHashMap<Long, Region> regions = new ConcurrentHashMap<>();
    private final AtomicLong clock = new AtomicLong();

    GroundBook(Path folder, int minY) {
        this.folder = folder;
        this.minY = minY;
    }
    int minY() { return minY; }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private static int slot(int cx, int cz) { return (cz & 15) << 4 | cx & 15; }
    private Region region(int cx, int cz) {
        var region = regions.computeIfAbsent(key(cx >> 4, cz >> 4), k -> new Region());
        region.used = clock.incrementAndGet();
        return region;
    }

    /** Returns whether the ground there is new or different. */
    boolean put(int cx, int cz, GroundChunk chunk) {
        var region = region(cx, cz);
        synchronized (region) {
            if (chunk.same(region.chunks[slot(cx, cz)])) return false;
            region.chunks[slot(cx, cz)] = chunk;
            region.changed = true;
            return true;
        }
    }

    /** Reads the file of that area first, if there is one. */
    @Override public GroundChunk chunk(int cx, int cz) {
        var region = region(cx, cz);
        synchronized (region) {
            if (!region.read) read(region, cx >> 4, cz >> 4);
            return region.chunks[slot(cx, cz)];
        }
    }

    private Path file(int x, int z) { return folder.resolve(x + "." + z + ".ground"); }

    private void read(Region region, int x, int z) {
        region.read = true;
        var file = file(x, z);
        if (!Files.isRegularFile(file)) return;
        try (var in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file))))) {
            // Another world height would shift every floor.
            if (in.readInt() != MAGIC || in.readInt() != minY) return;
            int count = in.readUnsignedShort();
            for (int i = 0; i < count; i++) {
                int slot = in.readUnsignedByte();
                var chunk = GroundChunk.read(in);
                if (region.chunks[slot] == null) region.chunks[slot] = chunk;
            }
        } catch (IOException e) { log("Could not read " + file.getFileName(), e); }
    }

    /** Writes what changed and lets go of areas that were not needed for longest. */
    void save() {
        for (var entry : regions.entrySet()) {
            int x = (int) (entry.getKey() >> 32), z = entry.getKey().intValue();
            var region = entry.getValue();
            GroundChunk[] chunks;
            synchronized (region) {
                if (!region.changed) continue;
                if (!region.read) read(region, x, z);
                chunks = region.chunks.clone();
                region.changed = false;
            }
            try { write(file(x, z), chunks); }
            catch (IOException e) {
                log("Could not save the ground", e);
                synchronized (region) { region.changed = true; }
                return;
            }
        }
        if (regions.size() <= KEEP) return;
        var old = regions.entrySet().stream().sorted(Comparator.comparingLong(e -> e.getValue().used)).limit(regions.size() - KEEP).toList();
        for (var entry : old) synchronized (entry.getValue()) { if (!entry.getValue().changed) regions.remove(entry.getKey()); }
    }

    private void write(Path file, GroundChunk[] chunks) throws IOException {
        Files.createDirectories(folder);
        var next = Files.createTempFile(folder, "ground-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(next))))) {
                out.writeInt(MAGIC);
                out.writeInt(minY);
                int count = 0;
                for (var chunk : chunks) if (chunk != null) count++;
                out.writeShort(count);
                for (int slot = 0; slot < chunks.length; slot++) {
                    if (chunks[slot] == null) continue;
                    out.writeByte(slot);
                    chunks[slot].write(out);
                }
            }
            try { Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(next, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(next); }
    }

    private static void log(String text, IOException e) { System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, text, e); }
}
