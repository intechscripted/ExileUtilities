package exiles.timers;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * A new version of the mod in the same place finds its settings in the config folder. A new instance has an empty one, so a copy
 * of the settings stays in the folder of the user, on this computer only. An instance that has settings of its own never gets others.
 */
public final class KeptSettings implements PreLaunchEntrypoint {
    private static final String MAIN = "exiles-timers.properties";
    private static final long LARGEST = 8L << 20;

    /** Before anything reads the settings. */
    @Override public void onPreLaunch() { follow(FabricLoader.getInstance().getConfigDir(), kept()); }
    static void register() { ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> keep(FabricLoader.getInstance().getConfigDir(), kept())); }

    private static Path kept() {
        String place = System.getProperty("exileutilities.kept");
        return place == null ? Path.of(System.getProperty("user.home"), ".exileutilities", "settings") : Path.of(place);
    }

    /** A new instance gets the copy. Any other one renews it, also when the game did not close well the last time. */
    static void follow(Path config, Path kept) {
        try {
            if (!ours(config).isEmpty()) { keep(config, kept); return; }
            for (var file : ours(kept)) copy(file, config.resolve(file.getFileName().toString()));
        } catch (IOException | RuntimeException e) { log("Could not take over the settings of another instance", e); }
    }
    /** Without the player's wish for it, the copy is taken away. */
    static void keep(Path config, Path kept) {
        try {
            if (!wanted(config)) { for (var file : ours(kept)) Files.delete(file); return; }
            for (var file : ours(config)) if (whole(file)) copy(file, kept.resolve(file.getFileName().toString()));
        } catch (IOException | RuntimeException e) { log("Could not keep the settings for other instances", e); }
    }
    private static boolean wanted(Path config) throws IOException {
        var file = config.resolve(MAIN);
        if (!Files.isRegularFile(file)) return true;
        var all = new Properties();
        try (Reader in = Files.newBufferedReader(file)) { all.load(in); }
        return !"false".equals(all.getProperty(Settings.Feature.KEEP_SETTINGS.name()));
    }
    private static List<Path> ours(Path folder) throws IOException {
        var all = new ArrayList<Path>();
        if (Files.isDirectory(folder)) try (var list = Files.newDirectoryStream(folder)) {
            for (var file : list) {
                String name = file.getFileName().toString();
                if ((name.equals(MAIN) || name.startsWith("exileutilities-") && (name.endsWith(".json") || name.endsWith(".properties")) && !name.contains(".damaged")) && Files.isRegularFile(file) && Files.size(file) <= LARGEST) all.add(file);
            }
        }
        return all;
    }
    /** A file that was cut off must not take the place of a good copy. */
    private static boolean whole(Path file) throws IOException {
        if (!file.toString().endsWith(".json")) return Files.size(file) > 0;
        String text = Files.readString(file).strip();
        return text.startsWith("{") && text.endsWith("}") || text.startsWith("[") && text.endsWith("]");
    }
    private static void copy(Path from, Path to) throws IOException {
        if (Files.isRegularFile(to) && Files.mismatch(from, to) < 0) return;
        Files.createDirectories(to.getParent());
        var next = Files.createTempFile(to.getParent(), "kept-", ".tmp");
        try {
            Files.copy(from, next, StandardCopyOption.REPLACE_EXISTING);
            try { Files.move(next, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(next, to, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(next); }
    }
    private static void log(String text, Exception e) { System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, text, e); }
}