package exiles.pages;

import exiles.combat.CombatHud;
import exiles.pages.AuctionView.Listing;
import exiles.timers.Settings;
import exiles.timers.mixin.MouseShade;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.FocusableTextWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

/** What is drawn around the server's auction menu: the refresh button, the cheapest and newest listings of one item, and its prices. */
final class AuctionPanels {
    /** Something that reacts to the mouse, in screen coordinates. */
    private record Hit(double x, double y, double w, double h, Runnable click, Listing listing, List<Component> tip, int column) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    /** The server's menu on the screen. */
    record Menu(int left, int top) {
        int right() { return left + WIDTH; }
        int bottom() { return top + HEIGHT; }
        /** The listing under the mouse, counted from the top. */
        int row(double x, double y) { return x < left + 6 || x >= right() - 6 || y < top + 51 ? -1 : (int) ((y - top - 51) / 18); }
    }
    /** Places in pixels of the panels. Each zoom step is a whole number of the screen's own pixels, so letters stay sharp. */
    record Box(int x, int y, int w, int h) {}
    record Layout(double zoom, Menu menu, Box cheapest, Box newest, Box item, Box history, boolean joined) {
        static int rows(Box list) { return Math.clamp((list.h() - HEAD - FOOT) / ROW, 0, 12); }
    }
    /** The numbers behind one search. Prices are for a single item. */
    record Prices(int listings, long units, double cheapest, double usual, double average, int left, int today, Listing latest, List<Listing> cheap, List<Listing> recent) {
        static Prices of(List<Listing> found) {
            if (found.isEmpty()) return null;
            var cheap = found.stream().sorted(Comparator.comparingDouble(Listing::each).thenComparingLong(Listing::price)).toList();
            var recent = found.stream().sorted(Comparator.comparingLong(Listing::seconds)).toList();
            int n = cheap.size();
            double usual = (cheap.get((n - 1) / 2).each() + cheap.get(n / 2).each()) / 2;
            // A few sellers ask for absurd amounts. They would make the average useless.
            var real = cheap.stream().filter(l -> l.each() <= usual * WILD).toList();
            return new Prices(n, found.stream().mapToLong(Listing::count).sum(), cheap.getFirst().each(), usual, real.stream().mapToDouble(Listing::each).average().orElse(usual),
                    n - real.size(), (int) found.stream().filter(l -> l.seconds() < 86400).count(), recent.getFirst(), cheap, recent);
        }
    }
    private static final int WIDTH = 270, HEIGHT = 163, ROW = 18, HEAD = 27, FOOT = 18, WILD = 4, GAP = 5, SIDE = 126, ITEM = 170, GROUP = WIDTH + GAP + ITEM, HIGHEST = 30, BUY = 26,
            PAST = 140, PAST_LEAST = 118, PAST_HEAD = 42, PAST_ROW = 22;
    /** How much room a form of the server needs on each side of the middle. */
    private static final int FORM = 160;
    /** Buying takes a second click when one item costs this many times as much as usual. */
    private static final int STEEP = 2;
    /** Below this many percent of its durability an item asks for a second click too. */
    private static final int WORN = 75, BROKEN = 40;
    private static final int EDGE = 0xFFA2654C, LIGHT = 0xFFFFF9DB, PAPER = 0xFFEAD7A1, SHADE = 0xFFECB48C, TILE = 0xFFD8AA7F, TILE_LOW = 0xFFB98A64, TILE_OVER = 0xFFE6BE95,
            RED = 0xFF954A41, RED_HIGH = 0xFFBE5E53, RED_LOW = 0xFF703731, INK = 0xFF4A2A1A, SOFT = 0xFF8A5A3A, PRICE = 0xFFA42BBF, GOOD = 0xFF2F7D32, BAD = 0xFFB23A2E, CREAM = 0xFFFFE9C4,
            GREEN = 0xFF709747, GREEN_HIGH = 0xFF8EC15A, GREEN_LOW = 0xFF547235, GOLD = 0xFFC98A2B, GOLD_HIGH = 0xFFE8B04E, GOLD_LOW = 0xFF94601A,
            DEAL = 0xFFC6BA80, DEAL_OVER = 0xFFD6CC96, DEAL_LOW = 0xFF97955A;
    private static final String[] TURN = {"..####..#", ".#....#.#", "#......##", "#....####", "#........", "#.......#", ".#.....#.", "..#####.."};
    /** The number in these names is how far below the line the letters are drawn. */
    private static final Identifier NORMAL = Identifier.fromNamespaceAndPath("minebounds", "dialog_text/n31"), SMALL = Identifier.fromNamespaceAndPath("minebounds", "dialog_text/s73");

    /** What is on sale in one place, and what was there before. */
    private record Slot(Listing now, Listing before, long since) {}
    private static final Map<String, Slot> slots = new HashMap<>();
    /** The listing that was searched from, as it stands in the menu and in the lists. */
    private static Listing pickedRow, pickedOffer;
    private static Listing armed;
    private static long armedAt;
    /** The part of the screen that holds the menu, where it was put, and how high the menu was before that. */
    private static AbstractWidget holder;
    private static int holderX, holderY, naturalTop;
    private static final List<Hit> hits = new ArrayList<>();
    private static final int[] pages = new int[3];
    /** Which trades are shown: all, bought or sold. */
    private static int kind;
    /** Where the history was last drawn. It stays there while the player fills in a form of the auction house. */
    private static Box pastBox;
    private static double pastZoom;
    private static int pastWidth, pastHeight;
    private static AuctionDesk.Search shown;
    private static int read = -1;
    private static Prices prices;
    private static boolean styled;
    /** Whether Shift was held during the click that is being handled. */
    private static boolean shift;
    /** Whether there is room for the prices next to the menu. */
    private static boolean roomy;
    private static double zoom = 1;
    private static int originX, originY;

    private AuctionPanels() {}

    static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> { if (!overlay) AuctionDesk.heard(message.getString()); });
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof DialogScreen<?>) || !CombatHud.on(mc)) return;
            hits.clear();
            // The menu must not react to the mouse where something of ours covers it.
            ScreenEvents.beforeExtract(screen).register((s, g) -> { if (AuctionDesk.on() && AuctionDesk.view(s) != null) arrange(mc, s); if (!ItemWiki.covers(s) && at(g.mouseX(), g.mouseY()) != null) ((MouseShade) g).exilesShade(true); });
            styled = mc.getResourceManager().getResource(NORMAL.withPath(p -> "font/" + p + ".json")).isPresent() && mc.getResourceManager().getResource(SMALL.withPath(p -> "font/" + p + ".json")).isPresent();
            // Before the tooltips, so that those stay on top.
            ScreenEvents.afterForeground(screen).register((s, g) -> draw(s, mc, g));
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                if (ItemWiki.covers(s)) return true;
                var hit = at(event.x(), event.y());
                if (hit == null) return true;
                if (event.isLeftMouse() && hit.click() != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
                    shift = event.hasShiftDown();
                    hit.click().run();
                }
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, h, v) -> {
                var hit = ItemWiki.covers(s) ? null : at(x, y);
                if (hit == null) return true;
                if (hit.column() >= 0) pages[hit.column()] -= (int) Math.signum(v);
                return false;
            });
        });
    }
    private static Hit at(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) if (hits.get(i).contains(x, y)) return hits.get(i);
        return null;
    }

    /** Where the server's menu is. Null for a menu that does not look like it. */
    static Menu menu(Screen screen) {
        var body = body(screen);
        return body == null || body.getWidth() < WIDTH ? null : new Menu(body.getX() + body.getWidth() / 2 - WIDTH / 2, body.getY() + BODY);
    }
    private static final int BODY = 15;
    private static FocusableTextWidget body(ContainerEventHandler parent) {
        for (var child : parent.children()) {
            if (child instanceof FocusableTextWidget text) return text;
            if (child instanceof ContainerEventHandler nested) { var found = body(nested); if (found != null) return found; }
        }
        return null;
    }
    /** The listing under the mouse in the server's own menu, or null. */
    static Listing under(Screen screen, double x, double y) {
        var menu = menu(screen);
        var view = AuctionDesk.view(screen);
        int row = menu == null ? -1 : menu.row(x, y);
        return row < 0 || view == null || !view.browse() || row >= view.listings().size() ? null : view.listings().get(row);
    }
    /** The listing under the mouse, in the server's menu or in one of the lists. */
    static Listing pointed(Minecraft mc, Screen screen) {
        double x = mc.mouseHandler.getScaledXPos(mc.getWindow()), y = mc.mouseHandler.getScaledYPos(mc.getWindow());
        var hit = at(x, y);
        return hit != null ? hit.listing() : under(screen, x, y);
    }
    static boolean fits(Minecraft mc, Screen screen) { return arrange(mc, screen) != null; }

    /** Moves the menu, so that it stands in the middle of the screen together with its panels. The server's own place is in the middle on its own. */
    private static Layout arrange(Minecraft mc, Screen screen) {
        var menu = menu(screen);
        if (menu == null) return null;
        AbstractWidget whole = null;
        for (var child : screen.children())
            if (child instanceof AbstractWidget widget && (child instanceof FocusableTextWidget || child instanceof ContainerEventHandler nested && body(nested) != null)) { whole = widget; break; }
        if (whole == null) return null;
        // A new menu, or one that the game has just put back, for example for another window size.
        if (whole != holder || whole.getX() != holderX || whole.getY() != holderY) naturalTop = menu.top();
        var layout = layout(naturalTop, screen.width, screen.height, mc.getWindow().getGuiScale());
        if (layout != null) {
            if (layout.menu().left() != menu.left()) whole.setX(whole.getX() + layout.menu().left() - menu.left());
            if (layout.menu().top() != menu.top()) whole.setY(whole.getY() + layout.menu().top() - menu.top());
        }
        holder = whole;
        holderX = whole.getX();
        holderY = whole.getY();
        return layout;
    }
    /**
     * The menu with the prices to its right, and the lists below as wide as both. On a low screen the lists go to the sides of the menu.
     * Null when nothing fits.
     */
    static Layout layout(int top, int width, int height, int scale) {
        var layout = joined(top, width, height, scale, 7);
        if (layout == null) layout = sides(top, width, height, scale);
        return layout == null ? joined(top, width, height, scale, 4) : layout;
    }
    private static Layout joined(int natural, int width, int height, int scale, int least) {
        int left = (width - GROUP) / 2, highest = Math.min(natural, HIGHEST);
        if (left < 3) return null;
        for (int step = scale; step >= Math.min(2, scale); step--) {
            double z = (double) step / scale;
            int rows = Layout.rows(new Box(0, 0, 0, (int) ((height - highest - HEIGHT - GAP - 3) / z) - 4));
            if (rows < least) continue;
            int tall = HEAD + FOOT + ROW * rows + 4, top = Math.clamp((int) ((height - HEIGHT - GAP - tall * z) / 2), highest, natural);
            // The history stands to the left, and everything together in the middle of the screen.
            Box past = null;
            int from = left, wide = Math.min(PAST, (int) ((width - 6 - GROUP - GAP) / z));
            if (wide < PAST_LEAST) wide = 0;
            else {
                int all = GROUP + GAP + (int) Math.ceil(wide * z);
                from = (width - all) / 2 + all - GROUP;
            }
            int x = (int) Math.round(from / z), end = (int) Math.floor((from + GROUP) / z), y = (int) Math.round((top + HEIGHT + GAP) / z), w = (end - x) / 2;
            int item = (int) Math.round((from + WIDTH + GAP) / z), above = (int) Math.round((top - 1) / z);
            if (wide > 0) past = new Box((int) Math.round((from - GAP) / z) - wide, above, wide, y + tall - above);
            return new Layout(z, new Menu(from, top), new Box(x, y, w, tall), new Box(x + w, y, end - x - w, tall), new Box(item, above, end - item, (int) Math.round((top + HEIGHT) / z) - above), past, true);
        }
        return null;
    }
    private static Layout sides(int top, int width, int height, int scale) {
        var menu = new Menu(width / 2 - WIDTH / 2, top);
        for (int step = scale; step >= 1; step--) {
            double z = (double) step / scale;
            int space = (int) (Math.min(width - menu.right() - GAP - 3, menu.left() - GAP - 3) / z), h = (int) ((height - 6) / z);
            if (space < SIDE) continue;
            int w = Math.min(space, 170), left = (int) Math.round((menu.left() - GAP) / z) - w, x = (int) Math.round((menu.right() + GAP) / z), y = (int) Math.ceil(3 / z);
            int item = HEIGHT + 1, rest = h - item - 4;
            if ((rest - HEAD - FOOT) / ROW < 2) continue;
            return new Layout(z, menu, new Box(left, y, w, Math.min(h, HEAD + FOOT + 4 + ROW * 12)), new Box(x, y + item + 4, w, Math.min(rest, HEAD + FOOT + 4 + ROW * 12)), new Box(x, y, w, item), null, false);
        }
        return null;
    }

    // ---- Drawing. Everything clickable is added to hits as it is drawn. ----

    private static void draw(Screen s, Minecraft mc, GuiGraphicsExtractor g) {
        ((MouseShade) g).exilesShade(false);
        hits.clear();
        if (ItemWiki.covers(s) || !AuctionDesk.on()) return;
        var view = AuctionDesk.view(s);
        var layout = view == null ? null : arrange(mc, s);
        var menu = view == null ? null : menu(s);
        roomy = layout != null;
        if (menu == null) { if (view == null && AuctionDesk.visiting()) beside(s, mc, g); return; }
        g.nextStratum();
        zoom = 1;
        var search = AuctionDesk.search;
        if (search != shown) { shown = search; read = -1; prices = null; if (search != null && search.before == null) pages[0] = pages[1] = 0; }
        if (search != null && read != AuctionDesk.version) { read = AuctionDesk.version; prices = Prices.of(List.copyOf(search.found)); }
        pickedRow = picked(view.listings());
        pickedOffer = prices == null ? null : picked(prices.recent());
        if (view.browse()) {
            refresh(g, menu);
            offers(g, mc.font, menu, view.listings());
        }
        String notice = AuctionDesk.notice();
        if (!notice.isEmpty()) {
            int w = mc.font.width(notice), x = (menu.left() + menu.right() - w) / 2, y = Math.max(3, menu.top() - 26);
            g.fill(x - 5, y - 4, x + w + 5, y + 12, 0xE0131B21);
            g.text(mc.font, notice, x, y, 0xFFFFE9C4, false);
        }
        if (layout != null) {
            zoom = layout.zoom();
            g.pose().pushMatrix();
            g.pose().scale((float) zoom, (float) zoom);
            paper(g, layout.item());
            var c = layout.cheapest();
            var n = layout.newest();
            if (layout.joined()) paper(g, new Box(c.x(), c.y(), c.w() + n.w(), c.h())); else { paper(g, c); paper(g, n); }
            list(g, mc.font, c, 0, "Cheapest", prices == null ? List.of() : prices.cheap());
            list(g, mc.font, n, 1, "Most recent", prices == null ? List.of() : prices.recent());
            pastBox = layout.history();
            pastZoom = zoom;
            pastWidth = s.width;
            pastHeight = s.height;
            if (pastBox != null) { paper(g, pastBox); past(g, mc, pastBox, true); }
            if (search != null) item(g, mc.font, layout.item(), search);
            // Without room of its own the history takes the place of the prices until there are some.
            else if (pastBox == null && !AuctionHistory.book().trades.isEmpty()) past(g, mc, layout.item(), true);
            else hint(g, mc.font, layout.item());
            g.pose().popMatrix();
        }
        tooltip(mc, g);
    }
    /** The history next to a form of the auction house, where the player may be about to choose a price. */
    private static void beside(Screen s, Minecraft mc, GuiGraphicsExtractor g) {
        if (pastBox == null || pastWidth != s.width || pastHeight != s.height) return;
        g.nextStratum();
        zoom = pastZoom;
        g.pose().pushMatrix();
        g.pose().scale((float) zoom, (float) zoom);
        // The server puts its forms in the middle, so the history makes room where it can.
        var b = pastBox;
        int clear = (int) ((s.width / 2 - FORM) / zoom) - b.w();
        b = new Box(Math.clamp(clear, Math.min(b.x(), (int) Math.ceil(3 / zoom)), b.x()), b.y(), b.w(), b.h());
        paper(g, b);
        past(g, mc, b, false);
        g.pose().popMatrix();
        tooltip(mc, g);
    }
    private static void tooltip(Minecraft mc, GuiGraphicsExtractor g) {
        var over = at(g.mouseX(), g.mouseY());
        if (over == null) return;
        if (over.listing() != null) {
            var stack = over.listing().stack();
            var lines = new ArrayList<>(Screen.getTooltipFromItem(mc, stack));
            lines.add(Component.literal("\u00a0"));
            lines.add(Component.literal((over.listing().own() ? "Your own listing" : "Sold by " + over.listing().seller()) + (over.listing().age().isEmpty() ? "" : ", listed " + ago(over.listing()))).withColor(0xB8C6CB));
            if (checks()) lines.add(Component.literal("Click: check its price").withColor(0x7F9399));
            lines.add(Component.literal((checks() ? "Shift + click" : "Click") + ": open this listing").withColor(0x7F9399));
            ItemWiki.directTooltip(stack, g.mouseX(), g.mouseY());
            g.setComponentTooltipForNextFrame(mc.font, lines, g.mouseX(), g.mouseY());
        } else if (!over.tip().isEmpty()) g.setComponentTooltipForNextFrame(mc.font, over.tip(), g.mouseX(), g.mouseY());
    }
    /** A seller can offer the same thing several times. Then it is the one of the same age. */
    private static Listing picked(List<Listing> listings) {
        var picked = AuctionDesk.search == null ? null : AuctionDesk.search.picked;
        return picked == null ? null : listings.stream().filter(picked::same).min(Comparator.comparingLong(l -> Math.abs(l.seconds() - picked.seconds()))).orElse(null);
    }
    private static void put(int x, int y, int w, int h, Runnable click, Listing listing, List<Component> tip, int column) { hits.add(new Hit(x * zoom, y * zoom, w * zoom, h * zoom, click, listing, tip, column)); }
    private static boolean over(GuiGraphicsExtractor g, int x, int y, int w, int h) { return g.mouseX() >= x * zoom && g.mouseX() < (x + w) * zoom && g.mouseY() >= y * zoom && g.mouseY() < (y + h) * zoom; }
    private static List<Component> tip(String first, String[] more) {
        var lines = new ArrayList<>(List.of(first));
        lines.addAll(List.of(more));
        return tip(lines.toArray(String[]::new));
    }
    private static List<Component> tip(String... lines) {
        var tip = new ArrayList<Component>();
        for (int i = 0; i < lines.length; i++) tip.add(i == 0 ? Component.literal(lines[i]) : Component.literal(lines[i]).withColor(0x9FB0B6));
        return tip;
    }

    /** The rows of the menu, with the price of one item and a buy button. */
    private static void offers(GuiGraphicsExtractor g, Font font, Menu menu, List<Listing> listings) {
        int x = menu.left() + 6, y = menu.top() + 51, w = WIDTH - 12, n = Math.min(5, listings.size());
        // Nothing of the server's own rows may show between ours.
        if (n > 0) g.fill(x, y, x + w, y + n * ROW - 2, PAPER);
        for (int i = 0; i < n; i++) row(g, font, listings.get(i), x, y + i * ROW, w, false, -1, i);
    }

    private static String whole(long price) { return String.format(Locale.ROOT, "%,d", price); }
    private static boolean buyable(Listing l) { return Settings.active.enabled(Settings.Feature.QUICK_BUY) && !l.own(); }
    /** The slot is the button's place on the screen. A listing that has only just moved there cannot be bought by a click that was meant for the one before. */
    private static void buy(GuiGraphicsExtractor g, Font font, String place, Listing l, int x, int y, int w, int h) {
        long now = System.nanoTime();
        var slot = slots.get(place);
        if (slot == null || !slot.now().same(l)) slots.put(place, slot = new Slot(l, slot == null ? null : slot.now(), now));
        else if (slot.now() != l) slots.put(place, slot = new Slot(l, slot.before(), slot.since()));
        boolean mine = AuctionDesk.buys(l), can = AuctionDesk.canBuy(), lit = can && over(g, x, y, w, h), sure = armed == l && now - armedAt < 3_000_000_000L;
        g.fill(x, y, x + w, y + h, !can && !mine ? TILE_LOW : sure ? GOLD_LOW : GREEN_LOW);
        g.fill(x, y, x + w - 1, y + h - 1, !can && !mine ? TILE : sure ? GOLD_HIGH : GREEN_HIGH);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, !can && !mine ? TILE_OVER : sure ? GOLD : lit ? GREEN_HIGH : GREEN);
        String label = mine ? "..." : sure ? "OK?" : "BUY";
        boolean small = width(font, label, false) > w - 4;
        text(g, font, label, x + (w - width(font, label, small) + 1) / 2, y + (h - (small ? 5 : 7)) / 2, can || mine ? 0xFFFFFFFF : TILE_LOW, small);
        String all = l.title() + " for " + whole(l.price()) + " gems";
        put(x, y, w, h, can ? () -> pay(place, l) : null, null, sure ? tip("Click again to buy", doubts(l, all)) : steep(l) || worn(l) ? tip("Buy", doubts(l, all, "Asks for a second click.")) : tip("Buy now", all, "One click, no confirm page."), -1);
    }
    /** What this listing's item usually costs, or 0 when the last search was for something else or found too little. */
    private static double usual(Listing l) { return prices == null || prices.listings() < 3 || AuctionDesk.search == null || !AuctionDesk.search.exact(l) ? 0 : prices.usual(); }
    private static boolean steep(Listing l) { return usual(l) > 0 && l.each() >= usual(l) * STEEP; }
    private static String times(Listing l) { return "Costs " + gems(Math.floor(l.each() / usual(l) * 10) / 10) + " times the usual price."; }
    /** How many percent of its durability are left, or -1 for an item that does not wear out. */
    private static int durability(Listing l) {
        long most = l.stack().getMaxDamage();
        return most <= 0 ? -1 : (int) ((most - l.stack().getDamageValue()) * 100 / most);
    }
    /** Whether so much of its durability is used up that the player should know before buying it. */
    private static boolean worn(Listing l) { return durability(l) >= 0 && durability(l) < WORN; }
    private static String wear(Listing l) {
        long most = l.stack().getMaxDamage(), left = most - l.stack().getDamageValue();
        return "Worn: only " + durability(l) + "% durability left (" + whole(left) + " of " + whole(most) + ").";
    }
    /** What is for sale, and everything that speaks against buying it. */
    private static String[] doubts(Listing l, String all, String... more) {
        var lines = new ArrayList<>(List.of(all));
        if (worn(l)) lines.add(wear(l));
        if (steep(l)) lines.add(times(l));
        lines.addAll(List.of(more));
        return lines.toArray(String[]::new);
    }
    private static void pay(String place, Listing l) {
        long now = System.nanoTime();
        var slot = slots.get(place);
        if (slot != null && slot.before() != null && now - slot.since() < 400_000_000L) return;
        if ((steep(l) || worn(l)) && !(armed == l && now - armedAt < 3_000_000_000L)) { armed = l; armedAt = now; return; }
        armed = null;
        AuctionDesk.buy(l);
    }

    private static void refresh(GuiGraphicsExtractor g, Menu menu) {
        boolean ready = AuctionDesk.canRefresh();
        int x = menu.left() + 5, y = menu.top() + 3;
        button(g, x, y, 17, 13, ready, () -> { if (AuctionDesk.canRefresh()) AuctionDesk.refresh(); },
                tip("Refresh listings", "Loads this page again.", "Point at any item and press " + ItemWiki.keyName(true) + " to compare its prices."), -1);
        arrow(g, x + 4, y + 2, ready ? CREAM : TILE);
    }
    private static void arrow(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int row = 0; row < TURN.length; row++) for (int i = 0; i < 9; i++) if (TURN[row].charAt(i) == '#') g.fill(x + i, y + row, x + i + 1, y + row + 1, color);
    }
    private static void paper(GuiGraphicsExtractor g, Box b) {
        int x = b.x(), y = b.y(), r = x + b.w(), d = y + b.h();
        // Clicks and the wheel must not reach what is behind.
        put(x, y, b.w(), b.h(), null, null, List.of(), -1);
        g.fill(x + 2, y, r - 2, d, EDGE);
        g.fill(x + 1, y + 1, r - 1, d - 1, EDGE);
        g.fill(x, y + 2, r, d - 2, EDGE);
        g.fill(x + 1, y + 1, r - 1, d - 1, PAPER);
        g.fill(x + 2, y + 1, r - 2, y + 2, LIGHT);
        g.fill(x + 1, y + 2, x + 2, d - 2, LIGHT);
        g.fill(x + 2, d - 2, r - 2, d - 1, SHADE);
        g.fill(r - 2, y + 2, r - 1, d - 2, SHADE);
    }
    private static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, Runnable click, List<Component> tip, int column) {
        boolean lit = on && over(g, x, y, w, h);
        g.fill(x, y, x + w, y + h, on ? RED_LOW : TILE_LOW);
        g.fill(x, y, x + w - 1, y + h - 1, on ? RED_HIGH : TILE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, lit ? RED_HIGH : on ? RED : TILE_OVER);
        put(x, y, w, h, on ? click : null, null, tip, column);
    }
    private static void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean lit) {
        g.fill(x, y, x + w, y + h, lit ? TILE_OVER : TILE);
        g.fill(x, y + h - 1, x + w, y + h, TILE_LOW);
    }

    private static Component styled(String text, boolean small) {
        if (!styled) return Component.literal(text);
        // The small letters stand apart unless each one is followed by a step back.
        String drawn = small ? String.join("\ue0ff", text.split("")) + "\ue0ff" : text;
        return Component.literal(drawn).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(small ? SMALL : NORMAL)));
    }
    private static boolean plain(String text) { return text.chars().allMatch(c -> c >= 32 && c < 127); }
    static int width(Font font, String text, boolean small) { return !styled && small ? (font.width(text) * 2 + 2) / 3 : plain(text) || !styled ? font.width(styled(text, small)) : font.width(text); }
    /** Draws letters with their top at y. */
    private static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color, boolean small) {
        if (styled && plain(text)) { g.text(font, styled(text, small), x, y - (small ? 73 : 31), color, false); return; }
        if (!small || styled) { g.text(font, text, x, y, color, false); return; }
        g.pose().pushMatrix();
        g.pose().translate(x, y - 1);
        g.pose().scale(2 / 3f, 2 / 3f);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }
    private static void right(GuiGraphicsExtractor g, Font font, String text, int right, int y, int color, boolean small) { text(g, font, text, right - width(font, text, small), y, color, small); }
    private static String cut(Font font, String text, int width, boolean small) {
        if (width(font, text, small) <= width) return text;
        while (!text.isEmpty() && width(font, text + "...", small) > width) text = text.substring(0, text.length() - 1);
        return text.stripTrailing() + "...";
    }
    /** A cut stone, 7 pixels wide. */
    private static void gem(GuiGraphicsExtractor g, int x, int y) {
        for (int row = 0; row < 7; row++) {
            int half = 3 - Math.abs(row - 3);
            g.fill(x + 3 - half, y + row, x + 4 + half, y + row + 1, row < 3 ? 0xFFF08CF0 : 0xFFC044CE);
            g.fill(x + 3 + (half + 1) / 2, y + row, x + 4 + half, y + row + 1, row < 4 ? 0xFFD35BE0 : 0xFF7E2596);
        }
        g.fill(x + 2, y + 2, x + 3, y + 3, 0xFFFFE6FF);
    }
    private static void price(GuiGraphicsExtractor g, Font font, String text, int right, int y, int color) {
        right(g, font, text, right, y, color, false);
        gem(g, right - width(font, text, false) - 9, y);
    }
    static String gems(double price) {
        for (var unit : new Object[][]{{1e12, "T"}, {1e9, "B"}, {1e8, "M"}})
            if (price >= (double) unit[0]) return String.format(Locale.ROOT, "%,.2f", price / (unit[1].equals("M") ? 1e6 : (double) unit[0])).replaceFirst("\\.?0+$", "") + unit[1];
        return price < 10 && price != Math.rint(price) ? String.format(Locale.ROOT, "%.1f", price) : String.format(Locale.ROOT, "%,d", Math.round(price));
    }
    private static String ago(Listing listing) { return listing.age().isEmpty() ? "" : listing.age().equals("just now") ? "just now" : listing.age() + " ago"; }
    /** How far this price is from the usual one, like -20%. */
    private static String gap(double price, double usual) {
        long off = Math.round((price / usual - 1) * 100);
        return off > 999 ? "+999%" : (off > 0 ? "+" : "") + off + "%";
    }

    /** A heading in the colours of the menu's own tabs. */
    private static void band(GuiGraphicsExtractor g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 13, RED_LOW);
        g.fill(x, y, x + w - 1, y + 12, RED_HIGH);
        g.fill(x + 1, y + 1, x + w - 1, y + 12, RED);
    }
    private static void list(GuiGraphicsExtractor g, Font font, Box b, int column, String title, List<Listing> listings) {
        put(b.x(), b.y(), b.w(), b.h(), null, null, List.of(), column);
        int x = b.x() + 5, w = b.w() - 10, rows = Layout.rows(b), many = Math.max(1, Math.ceilDiv(listings.size(), rows));
        pages[column] = Math.clamp(pages[column], 0, many - 1);
        band(g, x, b.y() + 4, w);
        text(g, font, title, x + (w - width(font, title, false)) / 2, b.y() + 7, CREAM, false);
        int from = pages[column] * rows;
        var page = listings.subList(from, Math.min(listings.size(), from + rows));
        if (w >= 160 && !page.isEmpty()) {
            // Every row is the same item, so the room goes to how many there are, what one costs and what the whole listing costs.
            int pay = width(font, "You pay", true), one = width(font, "Each", true);
            for (var l : page) { pay = Math.max(pay, width(font, gems(l.price()), false) + 9); one = Math.max(one, width(font, gems(l.each()), false)); }
            int right = x + w - BUY - 5, middle = right - pay - 9;
            text(g, font, "Amount", x + 21, b.y() + 20, SOFT, true);
            right(g, font, "Each", middle, b.y() + 20, SOFT, true);
            right(g, font, "You pay", right, b.y() + 20, SOFT, true);
            for (int i = 0; i < page.size(); i++) offer(g, font, page.get(i), x, b.y() + HEAD + i * ROW, w, middle, middle - one, column, i);
        } else {
            boolean small = page.stream().anyMatch(l -> width(font, l.title(), false) + width(font, gems(l.price()), false) + 36 > w);
            for (int i = 0; i < page.size(); i++) row(g, font, page.get(i), x, b.y() + HEAD + i * ROW, w, small, column, i);
        }
        if (listings.isEmpty()) {
            String none = AuctionDesk.search == null ? (checks() ? "Click a listing" : "Press " + ItemWiki.keyName(true) + " on an item") : AuctionDesk.search.busy ? "Searching..." : "Nothing found";
            text(g, font, none, x + (w - width(font, none, false)) / 2, b.y() + b.h() / 2 - 4, SOFT, false);
            return;
        }
        int y = b.y() + b.h() - FOOT, middle = b.x() + b.w() / 2;
        String at = "Page " + (pages[column] + 1) + "/" + many;
        text(g, font, at, middle - width(font, at, false) / 2, y + 4, INK, false);
        turn(g, font, middle - 47, y, "<", pages[column] > 0, column, -1);
        turn(g, font, middle + 31, y, ">", pages[column] < many - 1, column, 1);
    }
    private static void turn(GuiGraphicsExtractor g, Font font, int x, int y, String label, boolean on, int column, int by) {
        button(g, x, y, 16, 14, on, () -> pages[column] += by, List.of(), column);
        text(g, font, label, x + 8 - width(font, label, false) / 2, y + 3, on ? CREAM : TILE_LOW, false);
    }
    /** What every listing has in common: the picture, a green ground for a good price, and marks for the player's own and for the one that was searched from. */
    private static void ground(GuiGraphicsExtractor g, Listing l, int x, int y, int w, int column) {
        boolean lit = over(g, x, y, w, 16), deal = usual(l) > 0 && l.each() <= usual(l) * 0.8;
        tile(g, x, y, 16, 16, lit);
        g.fill(x + 18, y, x + w, y + 16, deal ? lit ? DEAL_OVER : DEAL : lit ? TILE_OVER : TILE);
        g.fill(x + 18, y + 15, x + w, y + 16, deal ? DEAL_LOW : TILE_LOW);
        g.item(l.stack(), x, y);
        if (l.own()) g.fill(x + 18, y, x + 20, y + 16, GREEN);
        if (l == pickedRow || l == pickedOffer) {
            g.fill(x + 18, y, x + w, y + 1, RED);
            g.fill(x + 18, y + 15, x + w, y + 16, RED);
            g.fill(x + 18, y, x + 19, y + 16, RED);
            g.fill(x + w - 1, y, x + w, y + 16, RED);
        }
        put(x, y, w, 16, () -> { if (checks() && !shift) AuctionDesk.check(Minecraft.getInstance(), l); else AuctionDesk.open(l); }, l, List.of(), column);
    }
    /** Whether a click on a listing compares its prices instead of opening it. */
    private static boolean checks() { return roomy && Settings.active.enabled(Settings.Feature.LISTING_CHECK); }
    /** When it was listed and by whom, after its durability and a mark when the last search did not have it yet. */
    private static void by(GuiGraphicsExtractor g, Font font, Listing l, int x, int y, int room) {
        int left = durability(l);
        if (left >= 0) {
            String tag = (room < 75 ? "" : "Dur ") + left + "%";
            int w = width(font, tag, true) + 4;
            g.fill(x, y - 1, x + w, y + 6, left < BROKEN ? RED : left < WORN ? GOLD_LOW : GREEN_LOW);
            text(g, font, tag, x + 2, y, 0xFFFFFFFF, true);
            x += w + 3;
            room -= w + 3;
        }
        if (AuctionDesk.search != null && AuctionDesk.search.exact(l) && AuctionDesk.search.fresh(l)) {
            text(g, font, "NEW", x, y, GOOD, true);
            int w = width(font, "NEW ", true) + 1;
            x += w;
            room -= w;
        }
        text(g, font, cut(font, ago(l) + (l.seller().isEmpty() ? "" : " - " + l.seller()), room, true), x, y, SOFT, true);
    }
    private static int shade(Listing l) { return usual(l) == 0 ? INK : l.each() < usual(l) * 0.95 ? GOOD : l.each() > usual(l) * 1.5 ? BAD : INK; }
    private static String off(Listing l) { return usual(l) > 0 && (l.each() < usual(l) * 0.95 || l.each() > usual(l) * 1.05) ? gap(l.each(), usual(l)) : ""; }
    /** A row in a wide list. The prices of one item stand below each other. */
    private static void offer(GuiGraphicsExtractor g, Font font, Listing l, int x, int y, int w, int one, int free, int column, int place) {
        boolean buy = buyable(l);
        int right = x + w - BUY - 5, left = x + 22;
        ground(g, l, x, y, w - BUY - 2, column);
        text(g, font, "x" + l.count(), left, y + 1, INK, false);
        by(g, font, l, left, y + 10, free - left - 4);
        String off = off(l);
        right(g, font, gems(l.each()), one, y + (off.isEmpty() ? 4 : 1), shade(l), false);
        right(g, font, off, one, y + 10, shade(l), true);
        price(g, font, gems(l.price()), right, y + 4, PRICE);
        if (buy) buy(g, font, "list" + column + place, l, x + w - BUY, y, BUY, 16);
    }
    /** A row in the menu itself or in a narrow list. */
    private static void row(GuiGraphicsExtractor g, Font font, Listing l, int x, int y, int w, boolean small, int column, int place) {
        boolean browse = column < 0, lit = over(g, x, y, w, 16), buy = buyable(l);
        int whole = w;
        if (browse) w -= BUY + 2;
        ground(g, l, x, y, w, column);
        int left = x + 22, right = x + w - 3, room = right - left;
        String price = browse ? whole(l.price()) : gems(l.price());
        price(g, font, price, right, y + 1, PRICE);
        // A long name gives way before the number of items does.
        String many = l.count() > 1 ? " x" + l.count() : "";
        text(g, font, cut(font, l.name(), room - width(font, price, false) - 12 - width(font, many, small), small) + many, left, y + (small ? 3 : 1), INK, small);
        String off = off(l), end = l.count() > 1 ? gems(l.each()) + " each" + (off.isEmpty() ? "" : "  " + off) : off;
        right(g, font, end, right, y + 10, shade(l), true);
        by(g, font, l, left, y + 10, room - width(font, end, true) - 4);
        // Narrow lists have the button in the place of the picture, while the mouse is on the row.
        if (buy && browse) buy(g, font, "menu" + place, l, x + whole - BUY, y, BUY, 16);
        else if (buy && lit) buy(g, font, "list" + column + place, l, x, y, 17, 16);
    }

    private static String[] purchases(List<AuctionHistory.Trade> buys) {
        var lines = new ArrayList<String>();
        for (var t : buys.subList(0, Math.min(5, buys.size()))) lines.add(gems(t.each()) + (t.count() > 1 ? " each, x" + t.count() + " for " + whole(t.price()) : "") + ", " + AuctionHistory.ago(t.time()));
        if (buys.size() > 1) lines.add("Average: " + gems(AuctionHistory.average(buys)));
        return lines.toArray(String[]::new);
    }
    /** A line of the history. What is still for sale is in it as well, from the time it was put up. */
    private record Line(AuctionHistory.Trade trade, boolean listed) {
        long time() { return trade.time() == 0 ? Long.MAX_VALUE : trade.time(); }
    }
    private static List<Line> lines(AuctionHistory.Book book) {
        var lines = new ArrayList<Line>();
        if (kind == 0) for (var o : book.listed.reversed()) lines.add(new Line(new AuctionHistory.Trade(true, o.name().equals(AuctionHistory.UNKNOWN) ? "New listing" : o.name(), o.count(), o.price(), o.time(), o.stack(), List.of(), false), true));
        for (var t : book.trades) if (kind == 0 || t.sold() == (kind == 2)) lines.add(new Line(t, false));
        if (kind == 0) lines.sort(Comparator.comparingLong(Line::time).reversed());
        return lines;
    }
    /** What the player bought and sold, with the price of one item. */
    private static void past(GuiGraphicsExtractor g, Minecraft mc, Box b, boolean menu) {
        var font = mc.font;
        put(b.x(), b.y(), b.w(), b.h(), null, null, List.of(), 2);
        int x = b.x() + 5, w = b.w() - 10, y = b.y() + 4;
        band(g, x, y, w);
        text(g, font, "History", x + (w - width(font, "History", false)) / 2, y + 3, CREAM, false);
        var all = AuctionHistory.book().trades;
        String[] names = {"All", "Bought", "Sold"};
        for (int i = 0; i < 3; i++) {
            int left = x + w * i / 3, wide = x + w * (i + 1) / 3 - left - (i < 2 ? 1 : 0), type = i;
            var some = all.stream().filter(t -> type == 0 || t.sold() == (type == 2)).toList();
            boolean on = kind == i, small = width(font, names[i], false) > wide - 4;
            tile(g, left, y + 15, wide, 13, !on && over(g, left, y + 15, wide, 13));
            if (on) { g.fill(left, y + 15, left + wide, y + 28, RED_LOW); g.fill(left, y + 15, left + wide, y + 27, RED); }
            text(g, font, names[i], left + (wide - width(font, names[i], small) + 1) / 2, y + (small ? 19 : 18), on ? CREAM : INK, small);
            put(left, y + 15, wide, 13, () -> { kind = type; pages[2] = 0; }, null,
                    tip(new String[]{"Everything", "What you bought", "What you sold"}[i], some.size() + (some.size() == 1 ? " trade" : " trades") + (i == 0 ? ", and " + AuctionHistory.book().listed.size() + " for sale." : " for " + whole(some.stream().mapToLong(AuctionHistory.Trade::price).sum()) + " gems.")), 2);
        }
        var trades = lines(AuctionHistory.book());
        if (trades.isEmpty()) {
            y = b.y() + b.h() / 2 - 18;
            for (String line : new String[]{"Nothing yet.", kind == 2 ? "What you sell" : kind == 1 ? "What you buy" : "What you trade", "shows up here."}) {
                text(g, font, line, x + (w - width(font, line, false)) / 2, y, SOFT, false);
                y += 12;
            }
            return;
        }
        right(g, font, "Price of one", x + w - 2, b.y() + 35, SOFT, true);
        int rows = Math.max(1, (b.h() - PAST_HEAD - FOOT) / PAST_ROW), many = Math.ceilDiv(trades.size(), rows);
        pages[2] = Math.clamp(pages[2], 0, many - 1);
        int from = pages[2] * rows;
        for (int i = from; i < Math.min(trades.size(), from + rows); i++) trade(g, mc, trades.get(i), x, b.y() + PAST_HEAD + (i - from) * PAST_ROW, w, menu);
        y = b.y() + b.h() - FOOT;
        int middle = b.x() + b.w() / 2;
        String at = pages[2] + 1 + "/" + many;
        text(g, font, at, middle - width(font, at, false) / 2, y + 4, INK, false);
        turn(g, font, middle - 47, y, "<", pages[2] > 0, 2, -1);
        turn(g, font, middle + 31, y, ">", pages[2] < many - 1, 2, 1);
    }
    private static void trade(GuiGraphicsExtractor g, Minecraft mc, Line line, int x, int y, int w, boolean menu) {
        var font = mc.font;
        var t = line.trade();
        boolean listed = line.listed(), known = !t.name().equals(AuctionHistory.UNKNOWN) && !(listed && t.stack().isEmpty()), lit = known && over(g, x, y, w, 20);
        tile(g, x, y, w, 20, lit);
        g.fill(x, y, x + 2, y + 20, listed ? GOLD : t.sold() ? GREEN : RED);
        if (!t.stack().isEmpty()) g.item(t.stack(), x + 3, y + 2);
        int left = x + 22, right = x + w - 3, room = right - left;
        String many = (t.count() > 1 ? " x" + t.count() : "") + (t.unsure() ? " ?" : "");
        boolean small = width(font, t.name() + many, false) > room;
        text(g, font, cut(font, t.name(), room - width(font, many, small), small) + many, left, y + (small ? 3 : 2), INK, small);
        String one = gems(t.each()), when = t.time() == 0 ? "" : AuctionHistory.ago(t.time());
        price(g, font, one, right, y + 11, PRICE);
        String word = listed ? "Listed" : t.sold() ? "Sold" : "Bought", said = word + " " + (when.equals("just now") ? "now" : when.replace(" ago", ""));
        text(g, font, cut(font, said, room - width(font, one, false) - 11, true), left, y + 13, listed ? GOLD_LOW : t.sold() ? GOOD : BAD, true);
        var lines = new ArrayList<String>();
        lines.add(word + " for " + whole(t.price()) + " gems, " + (t.late() ? "noticed " : "") + when);
        if (t.late()) lines.add("It was no longer among your listings.");
        if (t.count() > 1) lines.add(gems(t.each()) + " each");
        if (t.unsure()) {
            lines.add("The server does not say which item it was.");
            lines.add("You had these at this price: " + String.join(", ", t.maybe().stream().map(AuctionHistory.Own::title).distinct().toList()));
        }
        if (listed) lines.add(known ? "Still for sale. It changes to Sold once it is sold." : "Its name shows up once the mod has seen your listings.");
        else if (!known) lines.add("The server only said the price, and it was gone before the mod saw which item it was.");
        if (t.sold() && known && t.time() > 0) {
            var buys = AuctionHistory.book().buys(t.name()).stream().filter(b -> b.time() < t.time()).toList();
            if (!buys.isEmpty()) lines.add("You had paid " + gems(buys.getFirst().each()) + (buys.getFirst().count() > 1 ? " each." : "."));
        }
        if (known) lines.add(menu ? "Click: check its price" : "Click: check its price. This closes the form.");
        put(x, y, w, 20, known ? () -> AuctionDesk.compare(mc, t.name(), t.stack()) : null, null, tip(t.title(), lines.toArray(String[]::new)), 2);
    }

    /** What stands in the price panel before the first search. */
    private static void hint(GuiGraphicsExtractor g, Font font, Box b) {
        int x = b.x() + 5, w = b.w() - 10, y = b.y() + 26;
        band(g, x, b.y() + 4, w);
        text(g, font, "Price check", x + 5, b.y() + 7, CREAM, false);
        for (String line : checks() ? new String[]{"Click a listing", "or a past trade", "to see its prices."} : new String[]{"Point at an item", "and press " + ItemWiki.keyName(true), "to see its prices."}) {
            text(g, font, line, x + (w - width(font, line, false)) / 2, y, SOFT, false);
            y += 12;
        }
    }
    private static void item(GuiGraphicsExtractor g, Font font, Box b, AuctionDesk.Search search) {
        int x = b.x() + 5, w = b.w() - 10, y = b.y() + 4, right = x + w - 4;
        var picked = search.picked;
        band(g, x, y, w);
        text(g, font, "Price check", x + 5, y + 3, CREAM, false);
        button(g, x + w - 14, y, 13, 12, true, AuctionDesk::dismiss, tip("Close"), -1);
        text(g, font, "x", x + w - 10, y + 2, CREAM, false);
        boolean again = !search.busy;
        button(g, x + w - 29, y, 13, 12, again, AuctionDesk::again, tip("Search again", "Listings that were not there before are marked NEW."), -1);
        arrow(g, x + w - 27, y + 2, again ? CREAM : TILE_LOW);
        // The item.
        y += 15;
        tile(g, x, y, w, 24, false);
        if (!search.icon.isEmpty()) g.item(search.icon, x + 4, y + 4);
        String name = search.name + (picked != null && picked.count() > 1 ? " x" + picked.count() : "");
        boolean small = width(font, name, false) > w - 28;
        text(g, font, cut(font, name, w - 28, small), x + 24, y + (small ? 5 : 3), INK, small);
        if (picked != null || prices != null) {
            String price = gems(picked != null ? picked.price() : prices.cheapest());
            gem(g, x + 24, y + 13);
            text(g, font, price, x + 33, y + 13, PRICE, false);
            String note = picked == null ? "cheapest" : picked.count() > 1 ? gems(picked.each()) + " each" : "";
            text(g, font, note, x + 37 + width(font, price, false), y + 16, SOFT, true);
        }
        // Whether it is a good price, or how far the search is.
        y += 26;
        String say = "";
        int ground = TILE, low = TILE_LOW, ink = INK;
        if (search.busy) {
            int bar = w * Math.min(search.done, search.total) / Math.max(1, search.total);
            tile(g, x, y, w, 13, false);
            g.fill(x, y, x + bar, y + 12, TILE_OVER);
            say = "Reading page " + Math.min(search.done + 1, search.total) + "/" + search.total;
        } else {
            if (!search.problem.isEmpty()) { say = search.problem; ink = BAD; }
            else if (prices != null && prices.listings() > 2) {
                double price = picked != null ? picked.each() : prices.cheapest();
                boolean good = price < prices.usual() * 0.95, bad = price > prices.usual() * 1.05;
                String gap = gap(price, prices.usual()).substring(1);
                say = good ? gap + " below usual" : bad ? gap + " above usual" : "About the usual price";
                if (good) { ground = GREEN; low = GREEN_LOW; ink = 0xFFFFFFFF; }
                if (bad) { ground = RED; low = RED_LOW; ink = CREAM; }
            } else if (prices != null) say = "Too few to compare";
            else say = "Nothing found";
            g.fill(x, y, x + w, y + 13, low);
            g.fill(x, y, x + w, y + 12, ground);
        }
        boolean tight = width(font, say, false) > w - 6;
        say = cut(font, say, w - 6, tight);
        text(g, font, say, x + (w - width(font, say, tight)) / 2, y + (tight ? 4 : 3), ink, tight);
        // The numbers.
        y += 15;
        int end = b.y() + b.h() - 5;
        tile(g, x, y, w, end - y, false);
        x += 4;
        var buys = AuctionHistory.book().buys(search.name);
        if (prices == null && buys.isEmpty()) return;
        int step = Math.clamp((end - y - 14) / (buys.isEmpty() ? 6 : 7), 12, 18);
        text(g, font, "Price of one", x, y + 4, SOFT, true);
        y += 12;
        if (!buys.isEmpty()) y = value(g, font, "You paid", gems(buys.getFirst().each()), true, x, right, y, step, tip("What you paid for one", purchases(buys)));
        if (prices == null) return;
        y = value(g, font, "Usual", gems(prices.usual()), true, x, right, y, step, tip("The price in the middle", "Half of the listings ask for less, half for more."));
        y = value(g, font, "Cheapest", gems(prices.cheapest()), true, x, right, y, step, tip("The lowest price of one"));
        y = value(g, font, "Average", gems(prices.average()), true, x, right, y, step, tip("Average price of one", "From " + prices.listings() + " listings.", prices.left() == 0 ? "" : prices.left() + (prices.left() == 1 ? " listing" : " listings") + " far above the rest left out."));
        g.fill(x, y - 2, right, y - 1, TILE_LOW);
        y++;
        y = value(g, font, "Listings", String.format(Locale.ROOT, "%,d", prices.listings()) + (search.partial ? "+" : ""), false, x, right, y, step,
                tip("Listings found", String.format(Locale.ROOT, "%,d items in total.", prices.units()), search.partial ? "Only the newest and the cheapest pages were read." : ""));
        y = value(g, font, "Last 24h", "" + prices.today(), false, x, right, y, step, tip("Listed in the last 24 hours", "Many new listings mean that the price can still move."));
        value(g, font, "Newest", ago(prices.latest()), false, x, right, y, step, List.of());
    }
    private static int value(GuiGraphicsExtractor g, Font font, String label, String value, boolean gems, int x, int right, int y, int step, List<Component> tip) {
        text(g, font, label, x, y, SOFT, false);
        if (gems) price(g, font, value, right, y, PRICE); else right(g, font, value, right, y, INK, false);
        put(x, y - 2, right - x, step - 1, null, null, tip.stream().filter(line -> !line.getString().isEmpty()).toList(), -1);
        return y + step;
    }
}