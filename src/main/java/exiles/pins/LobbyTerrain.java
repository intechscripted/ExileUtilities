package exiles.pins;

import com.charted.map.data.Region;
import com.charted.map.data.HistoryRecord;
import com.charted.map.data.MapDimension;
import com.charted.map.data.RegionHistory;
import com.charted.map.data.Source;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;

public final class LobbyTerrain {
    private static final Map<Integer, Set<Long>> ISLAND = loadIsland();
    private static final Map<MapDimension, Map<Integer, HistoryRecord>> PREVIOUS = new WeakHashMap<>();

    private LobbyTerrain() {}

    private static Map<Integer, Set<Long>> loadIsland() {
        var chunks = new HashMap<Integer, Set<Long>>();
        try (var lines = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                LobbyTerrain.class.getResourceAsStream("/exiles-lobby-surface.tsv")), StandardCharsets.US_ASCII))) {
            for (String line; (line = lines.readLine()) != null;) {
                var fields = line.split("\t");
                chunks.computeIfAbsent(Integer.parseInt(fields[0]), ignored -> new HashSet<>())
                      .add(Long.parseUnsignedLong(fields[1], 16));
            }
        } catch (java.io.IOException err) {
            throw new IllegalStateException("Could not read the MineBounds lobby surfaces", err);
        }
        return Map.copyOf(chunks);
    }

    public static boolean pause(ClientLevel level) {
        if (level == null || level.dimension() != Level.OVERWORLD || level.getSeaLevel() != 63) return false;
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null) return false;
        String host = server.ip.split(":", 2)[0];
        if (!host.equalsIgnoreCase("play.minebounds.com") && !host.equalsIgnoreCase("minebounds.com")) return false;
        var spawn = level.getLevelData().getRespawnData();
        // Do not record the hub during the interval between login and the spawn packet.
        if (spawn == null || spawn.equals(LevelData.RespawnData.DEFAULT)) return true;
        var pos = spawn.pos();
        return pos.getX() == 325 && pos.getY() == 75 && pos.getZ() == -200;
    }

    public static boolean matchesMap(String id) {
        return (id.startsWith("mp:play.minebounds.com|") || id.startsWith("mp:minebounds.com|"))
                && id.endsWith("|minecraft:overworld");
    }

    // Include all 256 biome/height pairs, using names so palette reordering is harmless.
    public static long signature(Region.Copy tile, int chunk) {
        int start = (chunk / 32 * 16) * 512 + (chunk % 32 * 16);
        long value = 0xcbf29ce484222325L;
        for (int row = 0; row < 16; row++) {
            for (int column = 0; column < 16; column++) {
                int i = start + row * 512 + column;
                String biome = tile.biomeNames()[Short.toUnsignedInt(tile.biome()[i])];
                value = (value ^ biome.hashCode()) * 0x100000001b3L;
                value = (value ^ tile.height()[i]) * 0x100000001b3L;
            }
        }
        return value;
    }

    public static Region.Copy hideIsland(Region.Copy tile, String id) {
        if (tile.x() != 0 || tile.z() != -1 || !matchesMap(id)) return tile;
        for (var entry : ISLAND.entrySet()) {
            int chunk = entry.getKey();
            if (tile.source()[chunk] != Source.NONE.id && entry.getValue().contains(signature(tile, chunk))) {
                // This array belongs to Charted's rendering snapshot, never its saved region.
                tile.source()[chunk] = (byte) Source.NONE.id;
                if (tile.depth() != null) tile.depth()[chunk] = 0;
                if (tile.runs() != null) tile.runs()[chunk] = null;
                int start = (chunk / 32 * 16) * 512 + (chunk % 32 * 16);
                for (int row = 0; row < 16; row++) {
                    int from = start + row * 512;
                    java.util.Arrays.fill(tile.block(), from, from + 16, (short) 0);
                    if (tile.layer() != null) java.util.Arrays.fill(tile.layer(), from, from + 16, (byte) 0);
                    if (tile.gap() != null) java.util.Arrays.fill(tile.gap(), from, from + 16, (byte) 0);
                    if (tile.under() != null) java.util.Arrays.fill(tile.under(), from, from + 16, (short) 0);
                    if (tile.deep() != null) java.util.Arrays.fill(tile.deep(), from, from + 16, (short) 0);
                }
            }
        }
        return tile;
    }

    public static Region.Copy currentView(Region.Copy tile, MapDimension map) {
        if (tile.x() != 0 || tile.z() != -1 || !matchesMap(map.id())) return tile;
        return recover(tile, map.id(), () -> {
            synchronized (PREVIOUS) {
                return PREVIOUS.computeIfAbsent(map, m -> previousSurfaces(m.history(tile.x(), tile.z())));
            }
        });
    }

    public static Map<Integer, HistoryRecord> previousSurfaces(List<HistoryRecord> records) {
        var previous = new HashMap<Integer, HistoryRecord>();
        for (var record : records) {
            if (!ISLAND.containsKey(record.chunk()) || record.unmapped() || record.columns() != 256) continue;
            boolean main = true;
            for (String biome : record.biome()) {
                if (biome == null || !(biome.startsWith("minebounds:") || biome.equals("minecraft:basalt_deltas"))) {
                    main = false;
                    break;
                }
            }
            if (main) previous.merge(record.chunk(), record, (a, b) -> a.time() >= b.time() ? a : b);
        }
        return previous;
    }

    public static Region.Copy recover(Region.Copy tile, String id, Supplier<Map<Integer, HistoryRecord>> history) {
        byte[] before = tile.source().clone();
        hideIsland(tile, id);
        var restore = new ArrayList<HistoryRecord>();
        Map<Integer, HistoryRecord> previous = null;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == tile.source()[i]) continue;
            if (previous == null) previous = history.get();
            var record = previous.get(i);
            if (record != null) {
                restore.add(record);
                tile.source()[i] = before[i];
            }
        }
        if (restore.isEmpty()) return tile;
        // Charted applies the recorded surface using its own block and biome palettes.
        // Carry forward the current relief data of all unaffected chunks.
        var past = RegionHistory.at(tile, restore, 0);
        return new Region.Copy(tile.x(), tile.z(), past.blockNames(), past.biomeNames(),
                past.block(), past.height(), past.water(), past.biome(), past.light(), past.source(),
                tile.changes(), tile.under(), tile.layer(), tile.gap(), tile.runs(), tile.depth(),
                tile.deep(), tile.deepAt());
    }
}
