package exiles.timers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

public final class KeptSettingsCheck {
    private static void expect(Object actual, Object wanted) {
        if (!Objects.equals(actual, wanted)) throw new AssertionError(actual + " differs from " + wanted);
    }
    private static void put(Path folder, String name, String text) throws Exception { Files.createDirectories(folder); Files.writeString(folder.resolve(name), text); }
    private static String get(Path folder, String name) throws Exception { var file = folder.resolve(name); return Files.exists(file) ? Files.readString(file) : null; }

    public static void main(String[] args) throws Exception {
        var root = Files.createTempDirectory("kept-settings");
        Path first = root.resolve("first/config"), second = root.resolve("second/config"), third = root.resolve("third/config"), kept = root.resolve("home/settings");
        String map = "exileutilities-map.json", main = "exiles-timers.properties", combat = "exileutilities-combat-a.properties";
        // Nothing is there at the very first start.
        KeptSettings.follow(first, kept);
        expect(Files.exists(kept), false);
        put(first, main, "corner=top-left\nwarningMinutes=30\n");
        put(first, map, "{\"points\":[1]}");
        put(first, combat, "a=1");
        put(first, "exileutilities-map.damaged.json", "{");
        put(first, "options.json", "{}");
        KeptSettings.keep(first, kept);
        expect(get(kept, map), "{\"points\":[1]}");
        expect(get(kept, "options.json"), null);
        expect(get(kept, "exileutilities-map.damaged.json"), null);
        // A new instance gets everything, and only of this mod.
        put(second, "other.json", "{}");
        KeptSettings.follow(second, kept);
        expect(get(second, map), "{\"points\":[1]}");
        expect(get(second, main), get(first, main));
        expect(get(second, combat), "a=1");
        // One with settings of its own keeps them.
        put(third, map, "{\"points\":[3]}");
        KeptSettings.follow(third, kept);
        expect(get(third, map), "{\"points\":[3]}");
        expect(get(third, main), null);
        expect(get(kept, map), "{\"points\":[3]}");
        expect(get(kept, combat), "a=1");
        expect(get(kept, main), get(first, main));
        // A broken file does not replace a good copy.
        put(third, map, "{\"points\":[");
        KeptSettings.keep(third, kept);
        expect(get(kept, map), "{\"points\":[3]}");
        // Switched off, nothing stays behind, and the instance itself is not touched.
        put(second, main, "KEEP_SETTINGS=false\n");
        KeptSettings.keep(second, kept);
        expect(get(kept, map), null);
        expect(get(second, map), "{\"points\":[1]}");
        try (var all = Files.walk(root)) { all.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        System.out.println("Kept settings: all fine");
    }
}