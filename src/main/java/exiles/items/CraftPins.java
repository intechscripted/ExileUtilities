package exiles.items;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import exiles.combat.CombatHud;
import exiles.pages.WikiItems;
import exiles.timers.PanelSize;
import exiles.timers.TimerPlace;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

/** The items that the player wants to craft, and where their panel sits on the screen. */
public final class CraftPins {
    /** Carried is how many the player already had when pinning it, so an older one does not count as the result. */
    public record Pin(String id, int amount, int carried) {
        public String label() { return ItemBook.name(id) + (amount > 1 ? " ×" + amount : ""); }
    }
    private record Saved(List<Pin> pins, String corner, String place, Integer size) {}
    public static final int MOST = 5;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("exileutilities-crafts.json");
    private static List<Pin> pins = List.of();
    private static TimerPlace place;
    private static int size = PanelSize.NORMAL;
    private static List<CraftPlan> plans = List.of();
    private static Object plannedPins, plannedCounts;

    static { load(); }
    private CraftPins() {}

    private static void load() {
        if (!Files.isRegularFile(FILE)) return;
        try {
            var saved = new Gson().fromJson(Files.readString(FILE), Saved.class);
            if (saved == null) return;
            if (saved.pins != null) pins = saved.pins.stream().filter(p -> p != null && p.id != null && ItemBook.RECIPES.containsKey(p.id))
                    .map(p -> new Pin(p.id, Math.clamp(p.amount, 1, 64), Math.max(0, p.carried))).limit(MOST).toList();
            if (saved.corner != null && saved.corner.matches("(top|bottom)-(left|right)")) place = TimerPlace.parse(saved.corner, saved.place);
            if (saved.size != null) size = PanelSize.of(saved.size);
        } catch (IOException | JsonParseException e) {
            System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not read the pinned crafts", e);
        }
    }
    private static void save(List<Pin> next, TimerPlace at, int percent) throws IOException {
        var tmp = Files.createTempFile(FILE.getParent(), "eu-crafts-", ".tmp");
        try {
            Files.writeString(tmp, new Gson().toJson(new Saved(next, at == null ? null : at.corner(), at == null ? null : at.save(), percent)));
            try { Files.move(tmp, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING); }
            pins = List.copyOf(next);
            place = at;
            size = percent;
            moved = false;
        } finally { Files.deleteIfExists(tmp); }
    }

    public static List<Pin> all() { return pins; }
    /** Null until the player moves the panel. */
    public static TimerPlace place() { return place; }
    /** In percent. */
    public static int size() { return size; }
    private static boolean moved;
    /** Shows the panel in another place or size. Call store afterwards to keep it. */
    public static void adjust(TimerPlace value, int percent) {
        if (Objects.equals(value, place) && percent == size) return;
        place = value;
        size = percent;
        moved = true;
    }
    public static void store() throws IOException { if (moved) save(pins, place, size); }
    static Pin get(String id) { return pins.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null); }

    /** Pins the item, or removes it when it is pinned. Returns what happened. */
    static String toggle(String id) {
        if (!ItemBook.RECIPES.containsKey(id)) return ItemBook.name(id) + " has no crafting recipe.";
        if (get(id) != null) return remove(id);
        if (pins.size() >= MOST) return "You can pin " + MOST + " crafts. Unpin one first.";
        var next = new ArrayList<>(pins);
        next.add(new Pin(id, 1, Carried.count(id)));
        return change(next, "Pinned " + ItemBook.name(id) + ".");
    }
    public static String remove(String id) {
        return change(pins.stream().filter(p -> !p.id.equals(id)).toList(), "Unpinned " + ItemBook.name(id) + ".");
    }
    static String amount(String id, int amount) {
        return change(pins.stream().map(p -> p.id.equals(id) ? new Pin(id, Math.clamp(amount, 1, 64), p.carried) : p).toList(), "");
    }
    public static String clear() { return change(List.of(), "Unpinned every craft."); }
    private static String change(List<Pin> next, String done) {
        try { save(next, place, size); return done; }
        catch (IOException e) { return "Could not save the pinned crafts."; }
    }

    /** One plan for each pin, in order. Recalculated only when the pins or the inventory change. */
    static List<CraftPlan> plans() {
        var counts = Carried.counts();
        if (plannedPins != pins || plannedCounts != counts) {
            plannedPins = pins;
            plannedCounts = counts;
            plans = CraftPlan.all(pins, counts);
        }
        return plans;
    }

    /** The materials that the pinned crafts still need and that cannot be crafted. */
    public static java.util.Set<String> missing() {
        var ids = new java.util.TreeSet<String>();
        for (var plan : plans()) for (var step : plan.steps()) for (var part : step.parts()) if (!part.done() && !ItemBook.RECIPES.containsKey(part.id())) ids.add(part.id());
        return ids;
    }

    public static void commands(LiteralArgumentBuilder<FabricClientCommandSource> root) {
        root.then(literal("craft").executes(c -> {
            if (pins.isEmpty()) c.getSource().sendFeedback(Component.literal("Nothing pinned. Use /eu craft <item>, or right-click an item in the item list."));
            for (var plan : plans()) c.getSource().sendFeedback(Component.literal(ItemBook.name(plan.target()) + " · " + (plan.finished() ? "crafted" : plan.percent() + "%")));
            return 1;
        }).then(argument("item", StringArgumentType.greedyString()).suggests((c, b) -> {
              String typed = b.getRemainingLowerCase();
              ItemBook.SORTED.stream().filter(i -> ItemBook.RECIPES.containsKey(i.id()) && i.name().toLowerCase(Locale.ROOT).contains(typed)).forEach(i -> b.suggest(i.name()));
              if ("clear".startsWith(typed)) b.suggest("clear");
              return b.buildFuture();
          }).executes(c -> {
              String input = StringArgumentType.getString(c, "item").strip();
              if (input.equalsIgnoreCase("clear")) { c.getSource().sendFeedback(Component.literal(clear())); return 1; }
              String id = WikiItems.resolve(input);
              if (id == null || !CombatHud.on(c.getSource().getClient())) {
                  c.getSource().sendError(Component.literal(id == null ? "Unknown item. Choose one from the list." : "Join Exiles to pin a craft."));
                  return 0;
              }
              c.getSource().sendFeedback(Component.literal(toggle(id)));
              return 1;
          })));
    }
}
