package exiles.pages;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.mojang.serialization.JsonOps;
import exiles.combat.CombatHud;
import exiles.pages.AuctionView.Button;
import exiles.pages.AuctionView.Listing;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * What the player bought and sold in the auction house, so that they know what an item cost them when they sell it.
 * It listens to the chat and to the menus that are opened anyway, and never asks the server for anything.
 */
public final class AuctionHistory {
    /** One of the player's own listings. The server only says for how much something was sold, so this is how the item is found. The time is when it was put up, or 0. */
    record Own(String name, int count, long price, int damage, ItemStack stack, long time) {
        static Own of(Listing l, boolean browse) {
            String name = l.name(), item = AuctionSearch.clean(ItemWiki.itemName(l.stack()).replaceAll("\\p{Co}+", ""));
            // The page of the player's own listings may say more about them than their names.
            if (!browse && !AuctionSearch.label(item).isEmpty() && !AuctionSearch.label(name).startsWith(AuctionSearch.label(item))) name = item;
            return new Own(name, l.count(), l.price(), l.stack().getDamageValue(), l.stack(), l.age().isEmpty() ? 0 : System.currentTimeMillis() - l.seconds() * 1000);
        }
        /** The same one from an earlier look. What it says about the time is more exact, unless that does not fit the page. */
        Own since(Own earlier) { return earlier.time == 0 || time != 0 && Math.abs(time - earlier.time) > 86_400_000L ? this : new Own(name, count, price, damage, stack, earlier.time); }
        boolean same(Own o) { return count == o.count && price == o.price && damage == o.damage && name.equals(o.name); }
        String title() { return name + (count > 1 ? " x" + count : ""); }
    }
    /**
     * Maybe holds every listing that had this price, when they were not all the same item. Late means that the server did not say
     * anything: the listing was gone, and the time is when that was noticed.
     */
    record Trade(boolean sold, String name, int count, long price, long time, ItemStack stack, List<Own> maybe, boolean late) {
        double each() { return (double) price / count; }
        String title() { return name + (count > 1 ? " x" + count : ""); }
        boolean unsure() { return !maybe.isEmpty(); }
    }

    /** The trades of one account, the newest first. */
    static final class Book {
        static final int MOST = 500;
        final List<Trade> trades = new ArrayList<>();
        final List<Own> listed = new ArrayList<>();

        private void add(Trade trade) {
            trades.addFirst(trade);
            while (trades.size() > MOST) trades.removeLast();
        }
        void bought(String name, int count, long price, ItemStack stack, long now) { add(new Trade(false, name, count, price, now, stack, List.of(), false)); }
        /** The server says that something was put up for this price. What it was is on the next page that shows it. */
        void listed(long price, long now) { listed.add(new Own(UNKNOWN, 1, price, 0, ItemStack.EMPTY, now)); }
        /** The player took this back. False when it is not known. */
        boolean canceled(Own own) {
            for (int i = 0; i < listed.size(); i++) if (listed.get(i).same(own)) { listed.remove(i); return true; }
            for (int i = 0; i < listed.size(); i++) if (listed.get(i).price() == own.price() && listed.get(i).count() == own.count()) { listed.remove(i); return true; }
            return false;
        }
        void sold(long price, long now) {
            var may = listed.stream().filter(o -> o.price() == price).toList();
            if (may.isEmpty()) { add(new Trade(true, UNKNOWN, 1, price, now, ItemStack.EMPTY, List.of(), false)); return; }
            var own = may.getFirst();
            listed.remove(own);
            add(new Trade(true, own.name(), own.count(), price, now, own.stack(), may.stream().allMatch(o -> o.title().equals(own.title())) ? List.of() : may, false));
        }
        /** Some of the player's listings are on a page. True when one of them was not known. */
        boolean some(List<Own> page) {
            var fresh = new ArrayList<>(page);
            var known = new ArrayList<>(listed);
            pair(known, fresh, Own::same);
            pair(known, fresh, (a, b) -> a.price() == b.price() && a.count() == b.count() && !a.name().equals(UNKNOWN));
            for (var own : fresh) {
                for (int i = 0; i < listed.size(); i++) if (listed.get(i).name().equals(UNKNOWN) && listed.get(i).price() == own.price()) { own = own.since(listed.remove(i)); break; }
                listed.add(own);
            }
            boolean dated = false;
            for (int i = 0; i < listed.size(); i++) {
                var own = listed.get(i);
                var same = own.time() > 0 ? null : page.stream().filter(o -> o.time() > 0 && o.same(own)).findFirst().orElse(null);
                if (same != null) { listed.set(i, same); dated = true; }
            }
            unsold(fresh);
            return dated || !fresh.isEmpty();
        }
        /** Something that was put up before it counted as sold, and is still for sale, was never sold. */
        private void unsold(List<Own> fresh) {
            for (var own : fresh) if (own.time() > 0)
                for (int i = 0; i < trades.size(); i++) {
                    var t = trades.get(i);
                    if (t.late() && t.time() > own.time() + 60_000 && t.price() == own.price() && t.count() == own.count() && t.name().equals(own.name())) { trades.remove(i); break; }
                }
        }
        /**
         * Earlier versions could read the file twice at once, which doubled everything in it, and then took the second copies of the player's
         * listings for sold. Nothing tells those apart from real sales, so what was sold in the same way counts once. The purchases are exact.
         * The listings are read again on the next visit. True when there was something to repair.
         */
        boolean repair() {
            record Same(boolean sold, String name, int count, long price, long time) {}
            record Sale(String name, int count, long price) {}
            var once = new LinkedHashMap<Same, Trade>();
            for (var t : trades) once.putIfAbsent(new Same(t.sold(), t.name(), t.count(), t.price(), t.time()), t);
            if (once.size() == trades.size()) return false;
            var sales = new HashSet<Sale>();
            for (var own : listed) sales.add(new Sale(own.name(), own.count(), own.price()));
            trades.clear();
            once.values().stream().sorted(Comparator.comparingLong(Trade::time).reversed()).forEach(t -> {
                boolean first = !t.sold() || sales.add(new Sale(t.name(), t.count(), t.price()));
                if (!t.late() || first && !t.name().equals(UNKNOWN)) trades.add(t);
            });
            listed.clear();
            return true;
        }
        /** These are all of the player's listings. What is no longer among them was sold, except for this many that the player took back. */
        List<Trade> all(List<Own> page, int back, long now) {
            var gone = new ArrayList<>(listed);
            var fresh = new ArrayList<>(page);
            pair(gone, fresh, Own::same);
            // The pages do not always write a name in the same way.
            pair(gone, fresh, (a, b) -> a.price() == b.price() && a.count() == b.count());
            pair(gone, fresh, (a, b) -> a.price() == b.price() && a.name().equals(UNKNOWN));
            // The same thing for another price was changed and not sold.
            pair(gone, fresh, (a, b) -> a.name().equals(b.name()) && a.count() == b.count());
            var before = new ArrayList<>(listed);
            listed.clear();
            for (var own : page) {
                var same = before.stream().filter(own::same).findFirst().or(() -> before.stream().filter(o -> o.price() == own.price() && o.name().equals(UNKNOWN)).findFirst()).orElse(null);
                if (same != null) before.remove(same);
                listed.add(same == null ? own : own.since(same));
            }
            unsold(fresh);
            // What is still for sale was not the one that was sold.
            trades.replaceAll(t -> {
                if (!t.unsure()) return t;
                var left = new ArrayList<>(t.maybe());
                pair(left, new ArrayList<>(page), Own::same);
                if (left.size() != 1) return t;
                var own = left.getFirst();
                // The sale is in the book already, under the name of another one.
                if (!own.title().equals(t.title())) for (int i = 0; i < gone.size(); i++) if (gone.get(i).same(own)) { gone.remove(i); break; }
                return new Trade(true, own.name(), own.count(), t.price(), t.time(), own.stack(), List.of(), t.late());
            });
            for (; back > 0 && !gone.isEmpty(); back--) gone.removeLast();
            var sold = gone.stream().map(o -> new Trade(true, o.name(), o.count(), o.price(), now, o.stack(), List.of(), true)).toList();
            sold.forEach(this::add);
            return sold;
        }
        /** Takes away what is on both sides. */
        private static void pair(List<Own> one, List<Own> two, BiPredicate<Own, Own> same) {
            one.removeIf(a -> {
                for (int i = 0; i < two.size(); i++) if (same.test(a, two.get(i))) { two.remove(i); return true; }
                return false;
            });
        }
        /** What was bought of this item, the newest first. An item in the hand does not know the level that is in its listing's name. */
        List<Trade> buys(String item) {
            String name = AuctionSearch.label(item);
            if (name.isEmpty()) return List.of();
            return trades.stream().filter(t -> !t.sold()).filter(t -> { String other = AuctionSearch.label(t.name()); return other.equals(name) || other.startsWith(name + " lv "); }).toList();
        }
    }

    static final String UNKNOWN = "Unknown item";
    private static final Pattern AMOUNT = Pattern.compile("([\\d,]{1,24})\\W*$"), OFFER = Pattern.compile("(.+?)(?: x(\\d{1,6}))? for ([\\d,]{1,24}) gems");
    private static final Path FILE = Path.of("exileutilities-auction-history.json");

    /** Files of earlier versions have no number. */
    private static final int VERSION = 2;
    private record SavedOwn(String name, int count, long price, int damage, JsonElement icon, long time) {}
    private record SavedTrade(boolean sold, String name, int count, long price, long time, JsonElement icon, List<SavedOwn> maybe, boolean late) {}
    private record Saved(List<SavedTrade> trades, List<SavedOwn> listed, int version) {}

    private static Map<String, Saved> file;
    private static String account;
    private static Book book = new Book();
    /** Whether the player is looking at their own listings, and how many the menu last said there are. */
    private static boolean mine;
    private static int used = -1;
    /** The player's own listing that was clicked last, and how many were taken back without knowing which. */
    private static Own touched;
    private static int back;
    /** The pages of their own listings that the player has looked at, one after the other. */
    private static final List<List<Own>> turned = new ArrayList<>();
    /** Whether something was put up for sale since the listings were last read. */
    private static boolean news;

    private AuctionHistory() {}

    /** The trades of the account that is playing. Only for the render thread. */
    static Book book() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return book;
        String id = mc.player.getUUID().toString();
        if (!id.equals(account)) { account = id; mine = news = false; used = -1; touched = null; back = 0; load(); }
        return book;
    }

    /** Called for each line that the server writes. The listing is the one that was opened last, the offer is what the last buy button said. */
    static void heard(String text, Listing opened, String offer) {
        String said = AuctionSearch.label(text);
        if (said.startsWith("your listing was cancel")) {
            if (touched == null || !book().canceled(touched)) back++;
            touched = null;
            store();
            return;
        }
        if (said.startsWith("listed your item for ")) {
            long price = amount(text);
            if (price > 0) { book().listed(price, System.currentTimeMillis()); news = true; store(); }
            return;
        }
        boolean sold = said.startsWith("your item sold for ");
        if (!sold && (opened == null && offer.isEmpty() || !said.startsWith("you bought this item for "))) return;
        long price = amount(text);
        if (price <= 0) return;
        var book = book();
        if (sold) { book.sold(price, System.currentTimeMillis()); SaleToast.show(List.of(book.trades.getFirst())); }
        else if (opened != null && opened.price() == price) book.bought(opened.name(), opened.count(), price, opened.stack().copyWithCount(1), System.currentTimeMillis());
        else {
            var m = OFFER.matcher(offer);
            if (!m.matches() || amount(m.group(3)) != price) return;
            book.bought(m.group(1), m.group(2) == null ? 1 : Integer.parseInt(m.group(2)), price, ItemStack.EMPTY, System.currentTimeMillis());
        }
        store();
    }
    /** The number at the end of a line, or -1. */
    static long amount(String text) {
        var m = AMOUNT.matcher(text);
        if (!m.find()) return -1;
        String digits = m.group(1).replace(",", "");
        return digits.isEmpty() || digits.length() > 18 ? -1 : Long.parseLong(digits);
    }

    static void pressed(Button button) {
        if (button == Button.MINE) mine = true;
        else if (button == Button.SELL || button == Button.BROWSE) mine = false;
    }
    /** The player clicked a listing, maybe to take it back. */
    static void touched(Listing listing, boolean browse) { if (listing.own() || mine && !browse) touched = Own.of(listing, browse); }
    static int used() { return used; }
    /** Whether the player's listings are not the ones that are known. Something was sold then, or put up for sale. */
    static boolean due() { return used >= 0 && (news || back > 0 || used != book().listed.size()); }
    /** Every listing of the player, read from all pages of their own list. False when some are missing, because a listing that cannot be read must not count as sold. */
    static boolean all(List<Listing> found) {
        if (found.size() != used) return false;
        whole(found.stream().map(l -> Own.of(l, false)).toList());
        return true;
    }
    private static void whole(List<Own> page) {
        var book = book();
        if (!news && back == 0 && page.isEmpty() && book.listed.isEmpty()) return;
        var sold = book.all(page, back, System.currentTimeMillis());
        news = false;
        back = 0;
        store();
        SaleToast.show(sold);
    }
    /** Remembers the player's own listings on a page of the menu. */
    static void seen(AuctionView view) {
        var book = book();
        if (view.used() >= 0) used = view.used();
        if (view.browse()) mine = false;
        else if (!mine || view.buttons().containsKey(Button.BUY)) return;
        var page = view.listings().stream().filter(l -> mine || l.own()).map(l -> Own.of(l, !mine)).toList();
        // The player turns the pages of their own listings. After the last one all of them are known.
        if (!mine) turned.clear();
        while (turned.size() >= view.page()) turned.removeLast();
        if (mine && turned.size() == view.page() - 1) turned.add(page);
        boolean last = mine && view.page() == view.pages() && turned.size() == view.pages();
        var every = last ? turned.stream().flatMap(List::stream).toList() : List.<Own>of();
        if (used == 0 || last && every.size() == used) whole(every);
        else if (book.some(page)) store();
    }

    /** What the player paid for this item, in a few short lines. */
    public static List<Component> paid(ItemStack stack) {
        // The game also asks for these lines on other threads, where it prepares its item search.
        if (stack.isEmpty() || !Minecraft.getInstance().isSameThread() || !ready()) return List.of();
        var book = book();
        if (book.trades.isEmpty()) return List.of();
        String item = ItemWiki.itemName(stack);
        var names = new LinkedHashMap<String, List<Trade>>();
        for (var t : book.buys(item)) names.computeIfAbsent(AuctionSearch.label(t.name()), n -> new ArrayList<>()).add(t);
        var lines = new ArrayList<Component>();
        for (var buys : names.values()) {
            if (lines.size() == 3) break;
            var last = buys.getFirst();
            boolean level = !AuctionSearch.label(last.name()).equals(AuctionSearch.label(item));
            double usual = average(buys);
            lines.add(Component.literal("You paid " + AuctionPanels.gems(last.each()) + (last.count() > 1 ? " each" : "") + (level ? " for " + last.name() : "") + ", " + ago(last.time())
                    + (Math.round(usual) == Math.round(last.each()) ? "" : " (average " + AuctionPanels.gems(usual) + ")")).withColor(0xE39BF0));
        }
        return lines;
    }
    /** What one item cost on average, from the last ten purchases. */
    static double average(List<Trade> buys) {
        long gems = 0, items = 0;
        for (var t : buys.subList(0, Math.min(10, buys.size()))) { gems += t.price(); items += t.count(); }
        return (double) gems / items;
    }
    static String ago(long time) {
        long s = Math.max(0, (System.currentTimeMillis() - time) / 1000);
        return s < 60 ? "just now" : (s < 3600 ? s / 60 + "m" : s < 86400 ? s / 3600 + "h" : s / 86400 + "d") + " ago";
    }

    // ---- The file ----

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve(FILE); }
    private static void load() {
        book = new Book();
        if (file == null) {
            file = new HashMap<>();
            try {
                if (Files.isRegularFile(path())) {
                    Map<String, Saved> all = new Gson().fromJson(Files.readString(path()), new TypeToken<Map<String, Saved>>() {}.getType());
                    if (all != null) file.putAll(all);
                }
            } catch (IOException | JsonParseException e) {
                warn("read", e);
                // The next purchase writes a new file. The old one stays, in case it can be repaired.
                try { Files.move(path(), path().resolveSibling("exileutilities-auction-history.damaged.json"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) {}
            }
        }
        var saved = file.get(account);
        if (saved == null) return;
        var read = book;
        if (saved.trades != null) for (var t : saved.trades) if (t != null && t.name != null && t.count > 0)
            read.trades.add(new Trade(t.sold, t.name, t.count, t.price, t.time, stack(t.icon), t.maybe == null ? List.of() : t.maybe.stream().map(AuctionHistory::own).toList(), t.late));
        if (saved.listed != null) for (var o : saved.listed) if (o != null && o.name != null && o.count > 0) read.listed.add(own(o));
        if (saved.version < VERSION && read.repair()) {
            try { Files.copy(path(), path().resolveSibling("exileutilities-auction-history.before-repair.json"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { warn("copy", e); }
            System.getLogger("ExileUtilities").log(System.Logger.Level.INFO, "Repaired the auction history: {0} of {1} trades were copies.", saved.trades.size() - read.trades.size(), saved.trades.size());
            store();
        }
    }
    private static void store() {
        if (account == null || file == null) return;
        file.put(account, new Saved(book.trades.stream().map(t -> new SavedTrade(t.sold(), t.name(), t.count(), t.price(), t.time(), icon(t.stack()), t.unsure() ? t.maybe().stream().map(AuctionHistory::saved).toList() : null, t.late())).toList(),
                book.listed.stream().map(AuctionHistory::saved).toList(), VERSION));
        try {
            var tmp = Files.createTempFile(path().getParent(), "eu-history-", ".tmp");
            try {
                Files.writeString(tmp, new Gson().toJson(file));
                try { Files.move(tmp, path(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, path(), StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException e) { warn("save", e); }
    }
    private static void warn(String what, Exception e) { System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not " + what + " the auction history", e); }
    private static SavedOwn saved(Own o) { return new SavedOwn(o.name(), o.count(), o.price(), o.damage(), icon(o.stack()), o.time()); }
    private static Own own(SavedOwn o) { return new Own(o.name, o.count, o.price, o.damage, stack(o.icon), o.time); }

    /** Only what is needed to draw the item. The rest would make the file large. */
    private static JsonElement icon(ItemStack stack) {
        var mc = Minecraft.getInstance();
        if (stack.isEmpty() || mc.level == null) return null;
        var small = new ItemStack(stack.getItem());
        for (var type : List.of(DataComponents.ITEM_MODEL, DataComponents.CUSTOM_MODEL_DATA, DataComponents.DYED_COLOR, DataComponents.PROFILE, DataComponents.POTION_CONTENTS, DataComponents.ENCHANTMENT_GLINT_OVERRIDE)) copy(type, stack, small);
        return ItemStack.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), small).result().orElse(null);
    }
    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        T value = from.get(type);
        if (value != null) to.set(type, value);
    }
    private static ItemStack stack(JsonElement icon) {
        var mc = Minecraft.getInstance();
        if (icon == null || mc.level == null) return ItemStack.EMPTY;
        return ItemStack.CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), icon).result().orElse(ItemStack.EMPTY);
    }
    static boolean ready() { return AuctionDesk.on() && CombatHud.on(Minecraft.getInstance()); }
}
