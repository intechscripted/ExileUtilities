package exiles;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

public final class SharedPins {
    private static final System.Logger LOG = System.getLogger("Exiles waypoints");
    private static Path cachedDirectory;
    private static Path cachedFile;

    public static boolean isSection(Path directory) {
        if (directory == null || directory.getParent() == null) return false;
        Path network = directory.getParent().getFileName();
        if (network == null || !network.toString().equals("mp_play.minebounds.com")) return false;
        String name = directory.getFileName().toString();
        return name.equals("main") || name.matches("world-[0-9]+");
    }

    public static Path resolve(Path directory, String filename) {
        if (directory.equals(cachedDirectory)) return cachedFile;
        Path file = directory.resolve(filename);
        if (filename.equals("waypoints.json") && isSection(directory)) {
            Path root = directory.getParent();
            Path shared = root.resolve("exiles-shared-waypoints.json");
            try {
                if (Files.notExists(shared)) initialize(root, shared);
                file = shared;
            } catch (IOException | RuntimeException failure) {
                LOG.log(System.Logger.Level.ERROR, "Could not initialize shared waypoints. Using the original section file.", failure);
            }
        }
        cachedDirectory = directory;
        cachedFile = file;
        return file;
    }

    private static void initialize(Path root, Path shared) throws IOException {
        JsonObject book = new JsonObject();
        book.addProperty("version", 1);
        Map<String, JsonObject> pins = new LinkedHashMap<>();
        Map<String, Set<JsonElement>> lists = new LinkedHashMap<>();
        for (String field : List.of("declined", "hiddenGroups", "recentIcons")) {
            lists.put(field, new LinkedHashSet<>());
        }
        try (Stream<Path> sections = Files.list(root)) {
            for (Path section : sections.filter(SharedPins::isSection).sorted().toList()) {
                Path source = section.resolve("waypoints.json");
                if (Files.notExists(source)) continue;
                JsonObject old = JsonParser.parseString(Files.readString(source)).getAsJsonObject();
                if (old.get("version").getAsInt() != 1) throw new IOException("Unsupported waypoint version in " + source);
                for (JsonElement element : old.getAsJsonArray("waypoints")) {
                    JsonObject pin = element.getAsJsonObject();
                    pins.putIfAbsent(pin.get("id").getAsString(), pin);
                }
                for (var entry : lists.entrySet()) {
                    if (old.has(entry.getKey())) old.getAsJsonArray(entry.getKey()).forEach(entry.getValue()::add);
                }
            }
        }
        JsonArray waypoints = new JsonArray();
        pins.values().forEach(waypoints::add);
        book.add("waypoints", waypoints);
        lists.forEach((key, values) -> {
            JsonArray array = new JsonArray();
            values.forEach(array::add);
            book.add(key, array);
        });
        Path staging = Files.createTempFile(root, "exiles-pins-", ".tmp");
        try {
            Files.writeString(staging, book.toString());
            try {
                Files.move(staging, shared);
            } catch (FileAlreadyExistsException alreadyInitialized) {
                // Another game instance completed its first run.
            }
        } finally {
            Files.deleteIfExists(staging);
        }
    }
}
