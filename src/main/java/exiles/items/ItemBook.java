package exiles.items;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import exiles.combat.LootDisplay;
import exiles.pages.WikiItems;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Every Exiles item from the public wiki, with its recipe, its uses and the merchants that sell it. */
public final class ItemBook {
    public record Stat(String label, String value) {}
    public record Item(String id, String name, String kind, int rarity, int level, String model, List<Stat> stats, String source) {
        String subtitle() { return RARITIES[rarity] + " · " + kind; }
        int color() { return COLORS[rarity]; }
    }
    public record Part(String id, int count) {}
    /** Made at a "table", or by the merchant named here. */
    public record Recipe(String at, List<Part> from, int makes, int gems) {
        boolean table() { return at.equals("table"); }
        String title() { return table() ? "Runed Crafting Table" : "Made by " + at; }
    }
    public record Offer(String merchant, int price, String currency, int amount) {
        String text() { return String.format(Locale.ROOT, "%,d %s", price, currency) + (amount > 1 ? " for " + amount : ""); }
    }
    public record Spot(String name, int x, int y, int z) {}

    static final String[] RARITIES = {"Common", "Uncommon", "Rare", "Ultra Rare", "Hyper Rare"};
    static final int[] COLORS = {0xFFE0E5E8, 0xFF8AE399, 0xFF82C5FF, 0xFFE1A6FF, 0xFFFFD27C};
    /** The order of the item list: gear first, then what keeps you alive, then the rest. */
    private static final List<String> KINDS = List.of("Melee Weapon", "Ranged Weapon", "Magic Weapon", "Ammunition", "Plating", "Weave",
            "Buff", "Healing", "Material", "Single Use", "Utility", "Booster", "Trader's Goods", "Market Goods", "Objective", "Pet", "Trading Card", "Outfit");

    static final Map<String, Item> ITEMS = new HashMap<>();
    static final List<Item> SORTED;
    static final Map<String, Recipe> RECIPES = new HashMap<>();
    /** What each item is needed for. */
    static final Map<String, List<String>> USES = new HashMap<>();
    static final Map<String, List<Offer>> SHOPS = new HashMap<>();
    static final List<Spot> TABLES = new ArrayList<>();
    private static final Map<String, String> BY_MODEL = new HashMap<>();
    private static final Map<String, ItemStack> STACKS = new HashMap<>();

    static {
        try (var in = new InputStreamReader(Objects.requireNonNull(ItemBook.class.getResourceAsStream("/exiles-items.json")), StandardCharsets.UTF_8)) {
            var data = JsonParser.parseReader(in).getAsJsonObject();
            for (var row : data.getAsJsonArray("tables")) {
                var t = row.getAsJsonArray();
                TABLES.add(new Spot(t.get(0).getAsString(), t.get(1).getAsInt(), t.get(2).getAsInt(), t.get(3).getAsInt()));
            }
            for (var e : data.getAsJsonObject("items").entrySet()) {
                var o = e.getValue().getAsJsonObject();
                var stats = new ArrayList<Stat>();
                if (o.has("s")) for (var s : o.getAsJsonArray("s")) stats.add(new Stat(s.getAsJsonArray().get(0).getAsString(), s.getAsJsonArray().get(1).getAsString()));
                String model = o.has("m") ? o.get("m").getAsString() : "nexo:" + e.getKey();
                ITEMS.put(e.getKey(), new Item(e.getKey(), o.get("n").getAsString(), o.get("k").getAsString(), number(o, "r"), number(o, "l"),
                        model, List.copyOf(stats), o.has("g") ? o.get("g").getAsString() : ""));
                // Plain Minecraft icons are shared by too many items to tell them apart.
                if (!model.isEmpty() && !model.startsWith("minecraft:")) BY_MODEL.merge(model, e.getKey(), (a, b) -> "");
            }
            for (var e : data.getAsJsonObject("recipes").entrySet()) {
                var o = e.getValue().getAsJsonObject();
                var parts = new ArrayList<Part>();
                for (var p : o.getAsJsonArray("from")) {
                    var pair = p.getAsJsonArray();
                    parts.add(new Part(pair.get(0).getAsString(), pair.get(1).getAsInt()));
                    USES.computeIfAbsent(pair.get(0).getAsString(), k -> new ArrayList<>()).add(e.getKey());
                }
                RECIPES.put(e.getKey(), new Recipe(o.get("at").getAsString(), List.copyOf(parts), Math.max(1, number(o, "makes")), number(o, "gems")));
            }
            for (var e : data.getAsJsonObject("shops").entrySet()) {
                var offers = new ArrayList<Offer>();
                for (var row : e.getValue().getAsJsonArray()) {
                    JsonArray s = row.getAsJsonArray();
                    offers.add(new Offer(s.get(0).getAsString(), s.get(1).getAsInt(), s.get(2).getAsString(), s.get(3).getAsInt()));
                }
                SHOPS.put(e.getKey(), List.copyOf(offers));
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        Comparator<Item> order = Comparator.<Item>comparingInt(i -> KINDS.contains(i.kind()) ? KINDS.indexOf(i.kind()) : KINDS.size())
                .thenComparingInt(Item::level).thenComparingInt(Item::rarity).thenComparing(Item::name).thenComparing(Item::id);
        SORTED = ITEMS.values().stream().sorted(order).toList();
        USES.values().forEach(list -> list.sort(Comparator.comparing(ITEMS::get, order)));
    }

    private ItemBook() {}
    private static int number(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsInt() : 0; }
    /** Something a merchant sells, with its price as text. */
    public record Ware(String id, String price) {}
    private static final Map<String, List<Ware>> STOCK = new HashMap<>();
    private static final Map<String, String> BY_NAME = new HashMap<>();
    static {
        for (var item : SORTED) {
            BY_NAME.putIfAbsent(item.name().toLowerCase(Locale.ROOT), item.id());
            for (var offer : SHOPS.getOrDefault(item.id(), List.of()))
                STOCK.computeIfAbsent(offer.merchant().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(new Ware(item.id(), offer.text()));
        }
    }
    public static List<Ware> stock(String merchant) { return STOCK.getOrDefault(merchant.toLowerCase(Locale.ROOT), List.of()); }
    public static List<String> sellers(String id) { return SHOPS.getOrDefault(id, List.of()).stream().map(Offer::merchant).toList(); }
    /** Null when the wiki has no item with this name. */
    public static String idOf(String name) { return BY_NAME.get(name.toLowerCase(Locale.ROOT)); }
    public static String rarityName(int rarity) { return RARITIES[Math.clamp(rarity, 0, 4)]; }
    public static int rarityColor(int rarity) { return COLORS[Math.clamp(rarity, 0, 4)]; }
    public static String name(String id) { var item = ITEMS.get(id); return item == null ? id : item.name(); }

    /** The wiki id of an item in the game, or null when it is not an Exiles item. */
    static String of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var model = stack.get(DataComponents.ITEM_MODEL);
        String id = model == null ? null : BY_MODEL.get(model.toString());
        if (id != null && !id.isEmpty()) return id;
        id = LootDisplay.wikiSlug(stack);
        if (id == null) id = WikiItems.resolve(stack.getHoverName().getString());
        return id != null && ITEMS.containsKey(id) ? id : null;
    }

    /**
     * Words match the name. "@bow" matches the kind or rarity and "#boomer" what the item is about: its materials,
     * the merchants that sell it and the mobs that drop it. "@craftable" lists items with a recipe.
     */
    static List<Item> search(String query) {
        var words = query.toLowerCase(Locale.ROOT).replace('’', '\'').trim().split("\\s+");
        return SORTED.stream().filter(item -> Arrays.stream(words).allMatch(word -> matches(item, word))).toList();
    }
    /** The same search for an item in a menu. Something that is not from Exiles is found by its name. */
    static boolean matches(ItemStack stack, String query) {
        if (stack.isEmpty()) return false;
        var words = query.toLowerCase(Locale.ROOT).replace('’', '\'').trim().split("\\s+");
        String id = of(stack), name = stack.getHoverName().getString().replace('’', '\'');
        return Arrays.stream(words).allMatch(word -> has(name, word) || id != null && matches(ITEMS.get(id), word));
    }
    private static boolean matches(Item item, String word) {
        if (word.startsWith("@")) {
            String kind = word.substring(1);
            return kind.equals("craftable") ? RECIPES.containsKey(item.id()) : has(item.subtitle(), kind);
        }
        if (word.startsWith("#")) {
            String about = word.substring(1);
            var recipe = RECIPES.get(item.id());
            return about.isEmpty() || recipe != null && (has(recipe.title(), about) || recipe.from().stream().anyMatch(p -> has(name(p.id()), about)))
                    || SHOPS.getOrDefault(item.id(), List.of()).stream().anyMatch(o -> has(o.merchant(), about))
                    || LootDisplay.drops(item.id()).stream().anyMatch(d -> has(d.mob(), about));
        }
        return has(item.name(), word) || has(item.name().replace("'", ""), word);
    }
    private static boolean has(String text, String part) { return text.toLowerCase(Locale.ROOT).contains(part); }

    /** Draws the icon from the server's resource pack, or the first letter while the pack is not loaded. */
    public static void icon(GuiGraphicsExtractor g, String id, int x, int y) {
        var item = ITEMS.get(id);
        if (item == null) return;
        var mc = Minecraft.getInstance();
        var model = item.model().isEmpty() ? null : Identifier.parse(item.model());
        if (model == null || mc.getModelManager().getItemModel(model) instanceof MissingItemModel) {
            g.fill(x + 1, y + 1, x + 15, y + 15, 0xFF2B3A42);
            g.centeredText(mc.font, item.name().substring(0, 1), x + 8, y + 4, item.color());
            return;
        }
        g.fakeItem(STACKS.computeIfAbsent(id, k -> {
            var stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.ITEM_MODEL, model);
            return stack;
        }), x, y);
    }
    /** The same icon at half size, for text lines. */
    static void smallIcon(GuiGraphicsExtractor g, String id, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(.5F, .5F);
        icon(g, id, 0, 0);
        g.pose().popMatrix();
    }
}
