package exiles.items;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.fabricmc.loader.api.FabricLoader;

/** The items with a star, in the order in which the player added them. */
final class Favourites {
    private record Saved(List<String> items) {}
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("exileutilities-favourites.json");
    private static List<String> ids = List.of();

    static {
        if (Files.isRegularFile(FILE)) try {
            var saved = new Gson().fromJson(Files.readString(FILE), Saved.class);
            if (saved != null && saved.items != null) ids = saved.items.stream().filter(Objects::nonNull).distinct().toList();
        } catch (IOException | JsonParseException e) {
            System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not read the favourite items", e);
        }
    }
    private Favourites() {}

    /** A new list after each change, so callers can compare with ==. Items that the game no longer has are kept in the file only. */
    static List<String> all() { return ids; }
    static boolean has(String id) { return ids.contains(id); }
    /** Returns what happened. */
    static String toggle(String id) {
        boolean on = !has(id);
        var next = new ArrayList<>(ids);
        if (on) next.add(id); else next.remove(id);
        try {
            var tmp = Files.createTempFile(FILE.getParent(), "eu-favourites-", ".tmp");
            try {
                Files.writeString(tmp, new Gson().toJson(new Saved(next)));
                try { Files.move(tmp, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException e) { return "Could not save your favourites."; }
        ids = List.copyOf(next);
        return ItemBook.name(id) + (on ? " is now a favourite." : " is no longer a favourite.");
    }
}
