package exiles.pages;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

/** What one page of the server's auction menu says: its buttons, its place in the list and its listings. */
record AuctionView(Map<Button, ClickEvent> buttons, Sort sort, String query, int page, int pages, List<Listing> listings, String offer, int used) {
    enum Button {
        BROWSE("browse"), MINE("my listings"), SELL("sell"), SEARCH("search and filter"), CLEAR("clear search"), SORT("sort"), NEXT("next page"),
        PREVIOUS("previous page"), CLOSE("close"), BACK("back"), BUY("buy");
        private final String label;
        Button(String label) { this.label = label; }
        private static Button of(String tip) {
            String first = AuctionSearch.label(tip.lines().filter(line -> !line.isBlank()).findFirst().orElse(""));
            for (var button : values()) if (first.equals(button.label) || button == SORT && first.startsWith("sort ")) return button;
            return null;
        }
    }
    enum Sort {
        NEWEST, CHEAPEST, PRICIEST;
        private static Sort of(String tip) {
            String first = AuctionSearch.label(tip.lines().filter(line -> !line.isBlank()).findFirst().orElse(""));
            for (var sort : values()) if (first.startsWith("sort " + sort.name().toLowerCase(java.util.Locale.ROOT))) return sort;
            return null;
        }
    }
    record Listing(String name, ItemStack stack, int count, long price, String seller, String age, ClickEvent open) {
        /** The player's own listings cannot be bought. */
        boolean own() { return seller.equals(OWN); }
        String title() { return name + (count > 1 ? " x" + count : ""); }
        double each() { return (double) price / count; }
        /** A worn item is not the same as a new one, even when one seller asks the same for both. */
        boolean same(Listing other) { return count == other.count && price == other.price && seller.equals(other.seller) && name.equals(other.name) && stack.getDamageValue() == other.stack.getDamageValue(); }
        boolean sameOffer(Listing other) { return open.equals(other.open); }
        /** How long ago it was listed. Longer than a year when the menu does not say. */
        long seconds() {
            if (age.equals("just now")) return 0;
            var m = AGE.matcher(age);
            if (!m.lookingAt()) return 1L << 40;
            return Long.parseLong(m.group(1)) * switch (m.group(2)) { case "s" -> 1; case "m" -> 60; case "h" -> 3600; case "d" -> 86400; default -> 604800; };
        }
    }
    private static final String OWN = "Yours";
    private static final Pattern AGE = Pattern.compile("(\\d{1,9})([smhdw])"), PRICE = Pattern.compile("[\\d,]{1,24}"), PAGE = Pattern.compile("([\\d,]{1,9})/([\\d,]{1,9})"), USED = Pattern.compile("(\\d{1,4}) of \\d{1,4} listing slots"),
            BY = Pattern.compile("(?:by (\\S+)|(Yours))(?: - (.+?)(?: ago)?)?"), SINCE = Pattern.compile("Listed (just now|\\d{1,9}[smhdw])\\b.*"), TAKE = Pattern.compile("\\W*click to take back\\W*");

    /** A page of the list that everyone sees, and not the player's own listings or a purchase. */
    boolean browse() { return sort != null && buttons.containsKey(Button.SEARCH); }
    /** Whether the buy button on this page buys exactly this: the same item, the same number and the same price. */
    boolean sells(Listing l) {
        return buttons.containsKey(Button.BUY) && AuctionSearch.label(offer).equals(AuctionSearch.label(l.title() + String.format(java.util.Locale.ROOT, " for %,d gems", l.price())));
    }
    boolean filtered() { return buttons.containsKey(Button.CLEAR); }
    Button button(ClickEvent event) {
        for (var entry : buttons.entrySet()) if (entry.getValue().equals(event)) return entry.getKey();
        return null;
    }

    static AuctionView read(Dialog dialog) {
        var buttons = new EnumMap<Button, ClickEvent>(Button.class);
        var listings = new ArrayList<Listing>();
        var seen = new HashSet<ClickEvent>();
        var texts = new ArrayList<String>();
        var sort = new Sort[1];
        var query = new String[]{""};
        var offer = new String[]{""};
        int[] at = {1, 1}, used = {-1};
        for (var component : AuctionControls.text(dialog)) component.visitWithoutResult((style, part) -> {
            // The menu moves its text around with characters that have no letters.
            String text = part.replaceAll("\\p{Co}+", "").strip();
            var event = style.getClickEvent();
            if (event == null) {
                var page = PAGE.matcher(text);
                if (page.matches()) { at[0] = (int) number(page.group(1)); at[1] = Math.max(1, (int) number(page.group(2))); }
                else if (!text.isEmpty() && !text.equals("?")) texts.add(text);
                return Optional.empty();
            }
            if (!seen.add(event)) return Optional.empty();
            if (style.getHoverEvent() instanceof HoverEvent.ShowText hover) {
                String tip = hover.value().getString();
                var button = Button.of(tip);
                if (button != null) buttons.putIfAbsent(button, event);
                if (button == Button.SORT) sort[0] = Sort.of(tip);
                // How many listings the player has.
                if (button == Button.MINE) { var slots = USED.matcher(tip); if (slots.find()) used[0] = Integer.parseInt(slots.group(1)); }
                // The button itself says what it buys, and for how much.
                if (button == Button.BUY) offer[0] = tip.lines().filter(line -> !line.isBlank()).skip(1).findFirst().orElse("");
                // The search field shows what was searched for.
                if (button == Button.SEARCH && !texts.isEmpty()) query[0] = texts.getLast();
            } else if (style.getHoverEvent() instanceof HoverEvent.ShowItem hover) {
                var listing = listing(texts, hover.item(), event);
                if (listing != null) listings.add(listing);
            }
            texts.clear();
            return Optional.empty();
        }, Style.EMPTY);
        return new AuctionView(buttons, sort[0], buttons.containsKey(Button.CLEAR) ? query[0] : "", at[0], at[1], List.copyOf(listings), offer[0], used[0]);
    }
    /** The words and tips of a page in short, for the log. */
    static String describe(Dialog dialog) {
        var words = new java.util.LinkedHashSet<String>();
        for (var component : AuctionControls.text(dialog)) component.visitWithoutResult((style, part) -> {
            String text = part.replaceAll("\\p{Co}+", "").strip();
            if (!text.isEmpty()) words.add(text);
            if (style.getClickEvent() != null && style.getHoverEvent() instanceof HoverEvent.ShowText hover) words.add("[" + hover.value().getString().replaceAll("\\p{Co}+", "").strip().replaceAll("\\s*\\n\\s*", " / ") + "]");
            return Optional.empty();
        }, Style.EMPTY);
        String all = String.join(" | ", words);
        return all.length() > 1500 ? all.substring(0, 1500) : all;
    }
    private static Listing listing(List<String> texts, ItemStackTemplate item, ClickEvent open) {
        long price = -1;
        String name = null, seller = "", age = "";
        for (String text : texts) {
            var by = BY.matcher(text);
            var since = SINCE.matcher(text);
            if (PRICE.matcher(text).matches()) price = number(text);
            else if (by.matches()) { seller = by.group(1) == null ? OWN : by.group(1); age = by.group(3) == null ? "" : by.group(3); }
            // The page of the player's own listings says it in other words.
            else if (since.matches()) { seller = OWN; age = since.group(1); }
            else if (!TAKE.matcher(text).matches()) name = text;
        }
        if (price < 0 || name == null) return null;
        int count = Math.max(1, item.count());
        var stack = item.create();
        // The game refuses piles that are larger than it knows. One of them is enough for the picture.
        if (stack.isEmpty()) stack = item.withCount(1).create();
        if (count > 1 && name.endsWith(" x" + count)) name = name.substring(0, name.length() - (" x" + count).length());
        // Long names are cut off in the menu.
        if (name.endsWith("...") || name.endsWith("…")) {
            String whole = AuctionSearch.clean(stack.getHoverName().getString().replaceAll("\\p{Co}+", ""));
            if (!whole.isEmpty()) name = whole;
        }
        return new Listing(name, stack, count, price, seller, age, open);
    }
    private static long number(String text) {
        String digits = text.replace(",", "");
        return digits.isEmpty() || digits.length() > 18 ? 0 : Long.parseLong(digits);
    }
}