package exiles.pages;

import exiles.combat.CombatHud;
import exiles.pages.AuctionView.Button;
import exiles.pages.AuctionView.Listing;
import exiles.pages.AuctionView.Sort;
import exiles.timers.Settings;
import exiles.timers.mixin.AuctionDialogAccess;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.input.SingleOptionInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.world.item.ItemStack;

/**
 * Compares prices behind the auction menu. It turns the server's own pages, one at a time and only after the player asks for it,
 * and keeps the answers off the screen. Afterwards the menu goes back to where the player left it. It buys only the one listing whose
 * buy button the player pressed, and only when the server's own page asks for the same price. When the number of the player's own
 * listings has changed since the last visit, it also reads those once, to find out what was sold.
 */
public final class AuctionDesk {
    /** What the server filters its list by. */
    private record Filter(CompoundTag fields) {
        static Filter of(String query) {
            var fields = new CompoundTag();
            fields.putString("query", query);
            return new Filter(fields);
        }
    }
    /** A place in the server's list. Without a filter it is everything. */
    private record Goal(Filter filter, Sort sort, int page) {}

    /** One comparison, filled page by page. */
    static final class Search {
        final String name, label;
        ItemStack icon;
        /** The listing that the player pointed at, or null. */
        Listing picked;
        final List<Listing> found = new ArrayList<>();
        /** What an earlier look at the same item found, or null. */
        List<Listing> before;
        private List<Listing> newest;
        int done, total = 1;
        boolean busy = true, partial;
        String problem = "";
        Search(String name, ItemStack icon) { this.name = name; label = AuctionSearch.label(name); this.icon = icon; }
        /** The search also finds sellers and longer names. */
        boolean exact(Listing listing) { return AuctionSearch.label(listing.name()).equals(label); }
        boolean fresh(Listing listing) { return before != null && before.stream().noneMatch(listing::same); }
        private void add(AuctionView view, boolean again) {
            if (again && newest == null) newest = new ArrayList<>(found);
            for (var listing : view.listings()) {
                if (!exact(listing)) continue;
                // The cheapest pages repeat some of the newest ones. A seller can also list the same thing twice.
                var known = again ? newest.stream().filter(listing::same).findFirst() : Optional.<Listing>empty();
                if (known.isPresent()) newest.remove(known.get()); else found.add(listing);
                if (icon.isEmpty()) icon = listing.stack().copyWithCount(1);
            }
            done++;
        }
    }
    /** All pages up to WHOLE are read. A longer list is read from both ends. */
    private static final int WHOLE = 12, NEWEST_PAGES = 7, CHEAPEST_PAGES = 5;
    private static final int MOST_STEPS = 50, PAUSE = 1, PAGES_BACK = 5;
    private static final long SECOND = 1_000_000_000L;
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** What the lists show, or null. */
    static Search search;
    /** Goes up with each change of the results. */
    static int version;
    /** The search that is being filled. It is not on the screen while it only looks for one listing. */
    private static Search job;
    private static Listing seek;

    private static Object connection;
    private static int steps, pause;
    private static Runnable next, queued;
    private static Consumer<Dialog> answer;
    private static boolean passing, reopening;
    private static long askedAt, refreshedAt, openingAt, pendingUntil, seenAt;
    private static Listing opening;
    private static final Set<ClickEvent> opened = new HashSet<>();
    /** Every button that was used, by the player or by this class. The server answers each of them only once. */
    private static final Set<ClickEvent> spent = new HashSet<>();
    /** The button that the player pressed last, while the server has not answered it. */
    private static Button waiting;
    private static Screen waitingOn;
    private static long waitingAt;
    /** When the player last clicked in the menu. The answer to that must not be taken for one to a question of this class. */
    private static long clickedAt;
    /** Whether the player's own listings should be read, whether that is going on, how often it was begun in this visit, and how many there were when it was last done. */
    private static boolean look, looking;
    private static int looks, lookedAt = -1;
    /** The player can have 12 listings, so there are never this many pages of them. */
    private static final int OWN_PAGES = 8, LOOKS = 4;
    private static String pending;
    private static ItemStack pendingIcon;

    /** Where the server's menu is now, and its dialog when that is not on the screen. */
    private static AuctionView at;
    private static Holder<Dialog> held;
    private static Filter filter;
    /** Where the player left the list. Home is set while the server is somewhere else. */
    private static Goal last = new Goal(null, Sort.NEWEST, 1), home;
    private static Dialog readDialog;
    private static AuctionView readView;

    /** The listing whose page is being asked for, to buy it. */
    private static Listing buying;
    /** The listing that the server was last told to buy, and when. The time is 0 once the server has answered. */
    private static Listing bought;
    private static long boughtAt, tradeAt, noticeAt;
    private static boolean seekToBuy, gone, retried;
    private static String notice = "";
    /** What the last buy button said that it buys. */
    private static String offered = "";
    /** Whether the menu on the screen came from the auction house. A form to sell something counts too. */
    private static boolean visit;

    private AuctionDesk() {}

    static boolean on() { return Settings.active.enabled(Settings.Feature.AUCTION_LISTS); }
    static boolean visiting() { return visit; }
    static boolean busy() { return answer != null || next != null || queued != null; }

    /** The auction menu on this screen, or null. The search form is not one. */
    static AuctionView view(Screen screen) {
        if (!(screen instanceof AuctionDialogAccess access)) return null;
        var dialog = access.exilesDialog();
        if (dialog != readDialog) {
            readDialog = dialog;
            readView = AuctionControls.auctionMenu(dialog) && dialog.common().inputs().isEmpty() ? AuctionView.read(dialog) : null;
        }
        return readView;
    }

    /** The menu on this screen even when it is a form of the auction house, because that has the same tabs. */
    private static AuctionView tabs(Screen screen) {
        var view = view(screen);
        return view != null || !(screen instanceof AuctionDialogAccess access) || !AuctionControls.auctionMenu(access.exilesDialog()) ? view : AuctionView.read(access.exilesDialog());
    }

    // ---- What the player does ----

    /** Compares the prices of this item next to the auction menu, which opens first when it is not there. False when that is turned off. */
    static boolean compare(Minecraft mc, String name, ItemStack icon) {
        if (!on() || !CombatHud.on(mc)) return false;
        connect(mc);
        var screen = mc.gui.screen();
        if (view(screen) != null) {
            if (!AuctionPanels.fits(mc, screen)) return false;
            var picked = AuctionPanels.pointed(mc, screen);
            // Some items carry a level in their name, which only the listing knows.
            if (picked != null && AuctionSearch.label(picked.name()).startsWith(AuctionSearch.label(name))) {
                begin(picked.name(), picked.stack());
                search.picked = picked;
            } else begin(name, icon);
            return true;
        }
        pending = name;
        pendingIcon = icon;
        pendingUntil = System.nanoTime() + 20 * SECOND;
        mc.getConnection().sendCommand("ah");
        return true;
    }
    /** Compares the prices of this listing. When the last search found it already, only the mark moves. */
    static void check(Minecraft mc, Listing listing) {
        // A purchase that is on its way must not be stopped.
        if (!canBuy()) return;
        connect(mc);
        boolean known = search != null && search.exact(listing) && search.problem.isEmpty() && (search.busy || search.done >= search.total) && search.found.stream().anyMatch(listing::same);
        if (!known) begin(listing.name(), listing.stack());
        search.picked = listing;
    }
    static void again() {
        if (search == null || search.busy || view(Minecraft.getInstance().gui.screen()) == null) return;
        var old = search;
        begin(old.name, old.icon);
        search.before = old.found;
        search.picked = old.picked;
    }
    static void dismiss() {
        boolean running = search != null && search == job && busy();
        search = null;
        version++;
        if (running) start(() -> back(AuctionDesk::show));
    }
    private static void begin(String name, ItemStack icon) {
        if (search != null) search.busy = false;
        search = new Search(name, icon.isEmpty() ? icon : icon.copyWithCount(1));
        seek = null;
        version++;
        var fresh = search;
        start(() -> collect(fresh));
    }
    /** Loads the page that is open again. */
    static void refresh() {
        var mc = Minecraft.getInstance();
        if (!canRefresh() || view(mc.gui.screen()) == null) return;
        refreshedAt = System.nanoTime();
        mc.getConnection().sendCommand("ah");
    }
    static boolean canRefresh() { return !busy() && (refreshedAt == 0 || System.nanoTime() - refreshedAt > SECOND); }
    /** Opens the server's own page for this listing, where the player can buy it. */
    static void open(Listing listing) {
        if (search != null && search.exact(listing)) search.picked = listing;
        pauseSearch();
        AuctionHistory.touched(listing, true);
        if (boughtAt == 0) {
            bought = listing;
            tradeAt = System.nanoTime();
        }
        // The menu's buttons can work only once. The same listing on a fresh page has a new one.
        if (!opened.add(listing.open())) { find(listing, false); return; }
        opening = listing;
        openingAt = System.nanoTime();
        start(() -> send(listing.open()));
    }
    private static void find(Listing listing, boolean buy) {
        opening = null;
        pauseSearch();
        var look = new Search(listing.name(), listing.stack());
        start(() -> { seek = listing; seekToBuy = buy; collect(look); });
    }
    private static void pauseSearch() {
        if (search != null) search.busy = false;
        version++;
    }

    // ---- Buying ----

    static boolean canBuy() { return buying == null && !seekToBuy && boughtAt == 0; }
    static boolean buys(Listing listing) { return listing == buying || listing == bought && boughtAt != 0 || seekToBuy && listing == seek; }
    /** What came of the last purchase, or nothing. */
    static String notice() { return System.nanoTime() - noticeAt < 5 * SECOND ? notice : ""; }
    private static void tell(String text) { notice = text; noticeAt = System.nanoTime(); }
    /** Buys this listing. The player has pressed its button. */
    static void buy(Listing listing) {
        if (!canBuy()) return;
        connect(Minecraft.getInstance());
        pauseSearch();
        opening = null;
        tradeAt = System.nanoTime();
        tell("Buying " + listing.title() + "...");
        retried = false;
        if (opened.add(listing.open())) start(() -> openToBuy(listing)); else find(listing, true);
    }
    private static void openToBuy(Listing listing) {
        buying = listing;
        gone = false;
        tradeAt = askedAt = System.nanoTime();
        answer = dialog -> confirm(listing);
        send(listing.open());
    }
    private static void confirm(Listing listing) {
        buying = null;
        if (at.sells(listing)) {
            var event = at.buttons().get(Button.BUY);
            bought = listing;
            boughtAt = tradeAt = System.nanoTime();
            retried = false;
            held = null;
            at = null;
            send(event);
        } else if (at.browse()) {
            if (home == null) settle();
            back(AuctionDesk::show);
        } else {
            tell("Not bought. Check the price on this page.");
            show();
        }
    }
    /** Reads how a purchase ended. The server says so in the chat. */
    static void heard(String text) {
        if (AuctionHistory.ready()) {
            // Other shops use the same words.
            boolean here = connection != null && System.nanoTime() - seenAt < 10 * SECOND;
            AuctionHistory.heard(text, here ? bought : null, here ? offered : "");
        }
        if (System.nanoTime() - tradeAt > 5 * SECOND) return;
        String said = AuctionSearch.label(text);
        var target = boughtAt != 0 || buying == null ? bought : buying;
        if (said.startsWith("you bought this item")) {
            if (bought != null) { tell("Bought " + bought.title() + " for " + AuctionPanels.gems(bought.price())); forget(bought); }
        } else if (said.startsWith("that listing is no longer available")) {
            gone = true;
            opening = null;
            tell("Too late, that listing is gone.");
            if (target != null) forget(target);
        } else if (said.startsWith("you ") && said.matches(".*\\b(gems|enough|afford|inventory|cannot|can t|own listing)\\b.*")) tell(AuctionSearch.clean(text.replaceAll("[^\\x20-\\x7e]", " ")));
    }
    private static void forget(Listing listing) {
        if (search == null) return;
        for (int i = 0; i < search.found.size(); i++) if (search.found.get(i).same(listing)) { search.found.remove(i); break; }
        version++;
    }

    /** Called before a click in a menu is sent. False keeps it back, because the menu has to be put back first. */
    static boolean clicked(Screen screen, ClickEvent event) {
        if (event instanceof ClickEvent.Custom custom && custom.payload().orElse(null) instanceof CompoundTag tag && tag.contains("query")) {
            var fields = tag.copy();
            fields.remove("id");
            filter = new Filter(fields);
            return true;
        }
        var view = tabs(screen);
        if (view == null) return true;
        clickedAt = System.nanoTime();
        var button = view.button(event);
        if (button == null) for (var listing : view.listings()) if (event.equals(listing.open())) AuctionHistory.touched(listing, view.browse());
        AuctionHistory.pressed(button);
        if (!on() || button == Button.CLOSE || button == null && view(screen) == null) return true;
        boolean fresh = spent.add(event);
        if (button == null || button == Button.BUY) {
            if (!busy()) return true;
            start(() -> send(event));
            return false;
        }
        // A second click while the first one is still on its way.
        if (!fresh && waiting == button && waitingOn == screen) return false;
        if (fresh && !busy()) {
            waiting = button;
            waitingOn = screen;
            waitingAt = System.nanoTime();
            return true;
        }
        start(() -> lead(button));
        return false;
    }
    /** Goes where this button leads, when the one on the screen can no longer be used or the server is somewhere else. */
    private static void lead(Button button) {
        if (button == Button.BROWSE || button == Button.BACK) { list(AuctionDesk::show); return; }
        if (button == Button.MINE || button == Button.SELL) {
            var same = at == null ? null : at.buttons().get(button);
            if (same != null && !spent.contains(same)) { clickedAt = System.nanoTime(); send(same); return; }
        }
        list(() -> {
            var same = at.buttons().get(button);
            show();
            clickedAt = System.nanoTime();
            if (same != null) send(same);
        });
    }
    /** Turns to the list where the player left it, over a page that is not on the screen yet. */
    private static void list(Runnable then) {
        if (held == null) at = null;
        if (home == null) home = last;
        back(then);
    }

    // ---- The player's own listings ----

    private static void lookAtOwn() {
        looks++;
        if (at == null || !at.buttons().containsKey(Button.MINE) || !at.buttons().containsKey(Button.BROWSE)) return;
        looking = true;
        home = last;
        var own = new ArrayList<Listing>();
        press(Button.MINE, () -> readOwn(own, List.of(), 1));
    }
    private static void readOwn(List<Listing> own, List<Listing> before, int page) {
        var now = at.listings();
        // A page without a number only counts when it is not the one before it again.
        boolean turned = at.page() == page || at.pages() == 1 && !alike(now, before);
        if (turned) own.addAll(now);
        boolean more = at.page() < at.pages() || own.size() < AuctionHistory.used();
        if (turned && more && page < OWN_PAGES && at.buttons().containsKey(Button.NEXT)) { press(Button.NEXT, () -> readOwn(own, now, page + 1)); return; }
        looking = false;
        lookedAt = AuctionHistory.used();
        // Otherwise it is not the player's own page after all.
        boolean mine = !at.browse() || own.stream().allMatch(Listing::own);
        if (!mine || !AuctionHistory.all(own)) LOG.info("Auction: read {} of {} own listings, page {} ({}/{}), buttons {}: {}", own.size(), AuctionHistory.used(), page, at.page(), at.pages(), at.buttons().keySet(), held == null ? "" : AuctionView.describe(held.value()));
        press(Button.BROWSE, () -> back(AuctionDesk::show));
    }
    private static boolean alike(List<Listing> one, List<Listing> two) {
        if (one.size() != two.size()) return false;
        for (int i = 0; i < one.size(); i++) if (!one.get(i).same(two.get(i))) return false;
        return true;
    }

    // ---- What the server answers ----

    /** Called for every menu that the server opens. True keeps it off the screen. */
    public static boolean shown(Holder<Dialog> holder) {
        var mc = Minecraft.getInstance();
        if (passing || !mc.isSameThread() || !on()) return false;
        waiting = null;
        var dialog = holder.value();
        boolean auction = AuctionControls.auctionMenu(dialog), form = !dialog.common().inputs().isEmpty();
        if (answer != null) {
            var use = answer;
            answer = null;
            if (!auction) {
                // Something else came up. The player should see it.
                held = null;
                stop("Something else opened.");
                return false;
            }
            if (!form) {
                at = AuctionView.read(dialog);
                learn();
                held = holder;
                var waiting = queued;
                queued = null;
                if (waiting != null) { waiting.run(); return true; }
            }
            use.accept(dialog);
            return true;
        }
        if (!auction) return false;
        connect(mc);
        visit = true;
        if (form) return false;
        at = AuctionView.read(dialog);
        learn();
        held = null;
        opening = null;
        boughtAt = 0;
        if (!at.browse()) return false;
        if (home != null) {
            held = holder;
            reopening = true;
            start(() -> back(AuctionDesk::show));
            return held != null || busy();
        }
        settle();
        look = AuctionHistory.ready() && AuctionHistory.due() && AuctionHistory.used() != lookedAt && looks < LOOKS;
        return false;
    }
    private static void learn() {
        if (!at.offer().isEmpty()) offered = at.offer();
        AuctionHistory.seen(at);
    }
    /** The list on the screen is the one the player chose. */
    private static void settle() {
        if (!at.filtered()) filter = null;
        else {
            String shown = at.query().replaceAll("(?:\\.\\.\\.|…)$", "");
            // The server also remembers a search from an earlier visit.
            if (filter == null || !shown.isEmpty() && !filter.fields().getStringOr("query", "").strip().startsWith(shown.strip()) && !filter.fields().getStringOr("query", "").isBlank()) filter = Filter.of(shown);
        }
        last = new Goal(filter, at.sort(), at.page());
    }

    public static void tick(Minecraft mc) {
        if (connection == null) return;
        if (connection != mc.getConnection()) { reset(); return; }
        long now = System.nanoTime();
        var screen = mc.gui.screen();
        if (!(screen instanceof DialogScreen<?>)) { visit = false; if (!reopening) { lookedAt = -1; looks = 0; look = false; } }
        // Prices of an earlier visit are out of date.
        if (screen instanceof DialogScreen<?> || pending != null || busy()) seenAt = now;
        else if (search != null && now - seenAt > 2 * SECOND) { search = null; version++; }
        if (pending != null) {
            var view = view(screen);
            if (now > pendingUntil) { say(mc, "Auction search timed out for " + pending + "."); pending = null; }
            else if (view != null && !busy()) {
                String name = pending;
                pending = null;
                if (view.browse() && AuctionPanels.fits(mc, screen)) begin(name, pendingIcon); else AuctionSearch.fill(mc, name);
            }
        }
        if (waiting != null) {
            var button = waiting;
            if (screen != waitingOn) waiting = null;
            else if (!busy() && now - waitingAt > 2 * SECOND) {
                // The server did not react. The menu is opened again and the button pressed there.
                waiting = null;
                held = null;
                at = null;
                start(() -> lead(button));
            }
        }
        if (look && !busy() && pending == null && waiting == null && opening == null && boughtAt == 0 && now - clickedAt > 1.5 * SECOND) {
            var view = view(screen);
            // It waits while the player is on another page of the menu.
            if (home == null && view != null && view.browse() && last.page() <= PAGES_BACK) { look = false; start(AuctionDesk::lookAtOwn); }
        }
        if (busy() && !reopening && !(screen instanceof DialogScreen<?>)) {
            // The player closed the menu. An answer that is still on its way stays off the screen.
            next = queued = null;
            looking = false;
            if (answer != null) answer = dialog -> {};
            if (job != null) job.busy = false;
            job = null;
            seek = null;
            buying = null;
            seekToBuy = false;
            version++;
        }
        if (boughtAt != 0 && now - boughtAt > 1.5 * SECOND) {
            // The server bought it without a new page. The one on the screen still has the old listings.
            boughtAt = 0;
            if (view(screen) != null) {
                if (home == null) home = last;
                start(() -> back(AuctionDesk::show));
            }
        }
        if (answer != null && buying != null && now - askedAt > (gone ? 0.4 : 1.5) * SECOND) {
            // Its button no longer works, or somebody else was faster.
            var lost = buying;
            var waiting = queued;
            answer = null;
            buying = null;
            queued = null;
            if (waiting != null) waiting.run();
            else if (gone) {
                // The page on the screen still has it.
                at = null;
                if (home == null) home = last;
                start(() -> back(AuctionDesk::show));
            } else if (retried) stop("The auction house did not answer. Try again.");
            else {
                retried = true;
                find(lost, true);
            }
        }
        if (answer != null && now - askedAt > 5 * SECOND) {
            answer = null;
            at = null;
            var waiting = queued;
            queued = null;
            if (waiting != null) waiting.run(); else stop("The auction house did not answer. Try again.");
        }
        if (next != null && --pause <= 0) {
            var run = next;
            next = null;
            run.run();
        }
        if (opening != null && now - openingAt > 1.5 * SECOND) {
            var lost = opening;
            opening = null;
            if (view(screen) != null) find(lost, false);
        }
    }
    private static void connect(Minecraft mc) {
        if (connection == mc.getConnection()) return;
        reset();
        connection = mc.getConnection();
    }
    private static void reset() {
        connection = null;
        search = job = null;
        seek = opening = null;
        next = queued = null;
        answer = null;
        at = null;
        held = null;
        filter = null;
        home = null;
        pending = null;
        reopening = visit = false;
        offered = "";
        refreshedAt = 0;
        opened.clear();
        spent.clear();
        waiting = null;
        waitingOn = null;
        look = looking = false;
        looks = 0;
        lookedAt = -1;
        buying = bought = null;
        seekToBuy = false;
        boughtAt = tradeAt = noticeAt = 0;
        last = new Goal(null, Sort.NEWEST, 1);
        version++;
    }
    /** Ends the work and shows where the server is now, so that the buttons on the screen work. */
    private static void stop(String problem) {
        next = queued = null;
        if (looking) LOG.info("Auction: could not read the own listings. {}", problem);
        looking = false;
        if (search != null) { search.busy = false; search.problem = problem; }
        job = null;
        if (seekToBuy || buying != null || retried) tell("Not bought. " + problem);
        retried = false;
        seek = null;
        buying = null;
        seekToBuy = false;
        home = null;
        version++;
        if (held != null) {
            if (at != null && at.browse()) settle();
            show();
        }
        reopening = false;
    }
    private static void say(Minecraft mc, String text) { if (mc.player != null) mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(text)); }

    // ---- Turning pages ----

    /** Replaces what is being done. A question that is still open is answered first. */
    private static void start(Runnable run) {
        next = null;
        // The player did something else while their listings were read. That is begun again afterwards.
        if (looking) look = looks < LOOKS;
        looking = false;
        job = null;
        seek = null;
        buying = null;
        seekToBuy = false;
        steps = 0;
        if (answer != null) queued = run; else run.run();
    }
    private static void send(ClickEvent event) {
        spent.add(event);
        if (event instanceof ClickEvent.Custom custom) Minecraft.getInstance().getConnection().send(new ServerboundCustomClickActionPacket(custom.id(), custom.payload()));
    }
    /** Asks the server for one page and waits for it, after a short pause. */
    private static void ask(Runnable question, Consumer<Dialog> then) {
        if (++steps > MOST_STEPS) { stop("The auction house looks different than expected."); return; }
        pause = PAUSE;
        next = () -> {
            askedAt = System.nanoTime();
            answer = then;
            question.run();
        };
    }
    private static void press(Button button, Runnable then) {
        // Buying and selling are never pressed here.
        if (button == Button.BUY || button == Button.SELL) throw new IllegalArgumentException(button.name());
        var event = at.buttons().get(button);
        if (event == null) stop("The auction house looks different than expected.");
        // The page on the screen, where the player used it already. The menu is opened again for a new one.
        else if (spent.contains(event)) { at = null; ask(() -> Minecraft.getInstance().getConnection().sendCommand("ah"), dialog -> then.run()); }
        else ask(() -> send(event), dialog -> then.run());
    }
    /** Turns the server's list to this place, one step after another. */
    private static void go(Goal goal, Runnable then) {
        Runnable on = () -> go(goal, then);
        if (at == null) ask(() -> Minecraft.getInstance().getConnection().sendCommand("ah"), dialog -> on.run());
        else if (!at.browse()) press(at.buttons().containsKey(Button.BACK) ? Button.BACK : Button.BROWSE, on);
        else if (goal.filter() == null && at.filtered()) { filter = null; press(Button.CLEAR, on); }
        else if (goal.filter() != null && !(at.filtered() && goal.filter().equals(filter))) {
            var field = at.buttons().get(Button.SEARCH);
            ask(() -> send(field), form -> {
                var submit = submit(form, goal.filter());
                if (submit == null) { stop("The auction house looks different than expected."); return; }
                filter = goal.filter();
                ask(() -> send(submit), dialog -> {
                    // An answer without a filter would send this around in circles.
                    if (at.browse() && at.filtered()) on.run(); else stop("The auction house could not search for this.");
                });
            });
        }
        else if (at.sort() != goal.sort()) press(Button.SORT, on);
        else if (at.page() < Math.min(goal.page(), at.pages())) press(Button.NEXT, on);
        else if (at.page() > goal.page()) press(Button.PREVIOUS, on);
        else then.run();
    }
    /** The same answer that the search form gives when the player fills it in. */
    private static ClickEvent submit(Dialog form, Filter filter) {
        if (!(form instanceof ConfirmationDialog confirm) || !(confirm.yesButton().action().orElse(null) instanceof CustomAll action)) return null;
        var data = action.additions().map(CompoundTag::copy).orElseGet(CompoundTag::new);
        boolean asks = false;
        for (var input : confirm.common().inputs()) {
            String value = filter.fields().getStringOr(input.key(), "");
            if (input.control() instanceof TextInput text) {
                asks |= input.key().equals("query");
                if (value.length() > text.maxLength()) value = value.substring(0, text.maxLength()).strip();
            } else if (input.control() instanceof SingleOptionInput choice && value.isEmpty())
                value = choice.initial().or(() -> choice.entries().stream().findFirst()).map(SingleOptionInput.Entry::id).orElse("");
            data.putString(input.key(), value);
        }
        return asks ? new ClickEvent.Custom(action.id(), Optional.of(data)) : null;
    }

    private static void collect(Search into) {
        job = into;
        if (home == null) home = new Goal(last.filter(), last.sort(), last.page() <= PAGES_BACK ? last.page() : 1);
        var goal = Filter.of(into.name);
        go(new Goal(goal, Sort.NEWEST, 1), () -> read(into, goal, Sort.NEWEST));
    }
    private static void read(Search into, Filter goal, Sort sort) {
        boolean newest = sort == Sort.NEWEST;
        if (newest && at.page() == 1) {
            into.partial = at.pages() > WHOLE;
            into.total = into.partial ? NEWEST_PAGES + CHEAPEST_PAGES : at.pages();
        }
        into.add(at, !newest);
        version++;
        if (seek != null) {
            var same = at.listings().stream().filter(seek::same).findFirst().orElse(null);
            if (same != null) {
                boolean buy = seekToBuy;
                seek = null;
                seekToBuy = false;
                job = null;
                opened.add(same.open());
                if (buy) openToBuy(same); else send(same.open());
                return;
            }
        }
        int most = newest ? into.partial ? NEWEST_PAGES : WHOLE : CHEAPEST_PAGES;
        if (at.page() < Math.min(at.pages(), most)) go(new Goal(goal, sort, at.page() + 1), () -> read(into, goal, sort));
        else if (newest && into.partial) go(new Goal(goal, Sort.CHEAPEST, 1), () -> read(into, goal, Sort.CHEAPEST));
        else {
            into.busy = false;
            if (seek != null) { tell("Too late, that listing is gone."); forget(seek); }
            seek = null;
            seekToBuy = false;
            job = null;
            // The page of one listing stays open, because the player may be about to buy. The list goes back when that page is left.
            var open = view(Minecraft.getInstance().gui.screen());
            if (open != null && open.browse()) back(AuctionDesk::show);
        }
    }
    /** Turns the server's list back to where the player left it. */
    private static void back(Runnable then) {
        if (home == null) { then.run(); return; }
        go(home, () -> {
            home = null;
            last = new Goal(filter, at.sort(), at.page());
            then.run();
        });
    }
    /** Puts the newest answer on the screen, unless something else is there by now. */
    private static void show() {
        var mc = Minecraft.getInstance();
        var screen = mc.gui.screen();
        var dialog = held;
        held = null;
        boolean may = screen instanceof DialogScreen<?> || reopening && screen == null;
        reopening = false;
        if (dialog == null || !may || mc.getConnection() == null) return;
        passing = true;
        try { mc.getConnection().showDialog(dialog, screen); }
        finally { passing = false; }
    }
}