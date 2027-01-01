package exiles.pages;

import java.util.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.body.*;
import net.minecraft.server.dialog.input.*;

public final class AuctionCheck {
    static void check(boolean result) { if (!result) throw new AssertionError(); }
    static class Form extends Screen {
        Form() { super(null, null, Component.literal("Auction House")); }
        <W extends AbstractWidget> W widget(W w) { return addRenderableWidget(w); }
    }
    static MultiActionDialog dialog(String title, List<Input> inputs, List<DialogBody> body, String... buttons) {
        var common = new CommonDialogData(Component.literal(title), Optional.empty(), true, false, DialogAction.NONE, body, inputs);
        return new MultiActionDialog(common, Arrays.stream(buttons).map(s -> new ActionButton(
                new CommonButtonData(Component.literal(s), 120), Optional.empty())).toList(), Optional.empty(), 1);
    }
    static ClickEvent action(String id) { return new ClickEvent.Custom(Identifier.fromNamespaceAndPath("example", id), Optional.empty()); }
    static MutableComponent glyph(String glyph, ClickEvent event, String tip) {
        Style style = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("minebounds","auction_dialog")))
                .withClickEvent(event);
        if (tip != null) style = style.withHoverEvent(new HoverEvent.ShowText(Component.literal(tip)));
        return Component.literal(glyph).setStyle(style);
    }
    static Dialog browse(Component body) {
        return dialog("\ue000", List.of(), List.of(new PlainMessage(body, 300)), "Back");
    }
    static MutableComponent row(String price, String name, String by, int count, String id) {
        var stack = new net.minecraft.world.item.ItemStackTemplate(net.minecraft.world.item.Items.PAPER, count);
        return Component.literal(price).append(Component.literal("\ue017")).append(Component.literal(name)).append(Component.literal(String.join("\ue0ff", by.split(""))))
                .append(Component.literal("\ue016").setStyle(Style.EMPTY.withClickEvent(action(id)).withHoverEvent(new HoverEvent.ShowItem(stack))));
    }
    static void lists() throws Exception {
        var bind = net.minecraft.core.Holder.Reference.class.getDeclaredMethod("bindComponents", net.minecraft.core.component.DataComponentMap.class);
        bind.setAccessible(true);
        bind.invoke(net.minecraft.world.item.Items.PAPER.builtInRegistryHolder(), net.minecraft.core.component.DataComponentMap.EMPTY);
        var page = Component.empty().append(Component.literal("BROWSE")).append(glyph("\ue007", action("browse"), "ʙʀᴏᴡꜱᴇ\nEvery listing")).append(glyph("\ue000", action("close"), "Close"))
                .append(Component.literal("Pet Candy")).append(glyph("\ue00b", action("search"), "ꜱᴇᴀʀᴄʜ ᴀɴᴅ ꜰɪʟᴛᴇʀ\nFind items")).append(Component.literal("x")).append(glyph("\ue00c", action("clear"), "ᴄʟᴇᴀʀ ꜱᴇᴀʀᴄʜ"))
                .append(Component.literal("NEWEST")).append(glyph("\ue00b", action("sort"), "ꜱᴏʀᴛ: ɴᴇᴡᴇꜱᴛ ꜰɪʀꜱᴛ\nleft-click for cheapest first")).append(Component.literal("2/1,040"))
                .append(row("52,000", "Pet Candy x3", "by Some_One - 2h ago", 3, "one")).append(row("9,999", "Pet Candy", "by x - just now", 1, "two"))
                .append(row("1,000,000,000,000", "Greater Pet Candy", "by x - 5d ago", 1, "three")).append(glyph("\ue000", action("next"), "ɴᴇxᴛ ᴘᴀɢᴇ\nPage 3 of 1040"));
        var view = AuctionView.read(browse(page));
        check(view.browse() && view.filtered() && view.sort() == AuctionView.Sort.NEWEST && view.page() == 2 && view.pages() == 1040 && view.query().equals("Pet Candy"));
        check(view.buttons().get(AuctionView.Button.NEXT).equals(action("next")) && !view.buttons().containsKey(AuctionView.Button.PREVIOUS) && !view.buttons().containsKey(AuctionView.Button.BUY));
        check(view.button(action("clear")) == AuctionView.Button.CLEAR && view.button(action("one")) == null);
        check(view.listings().size() == 3);
        var first = view.listings().getFirst();
        check(first.name().equals("Pet Candy") && first.count() == 3 && first.price() == 52000 && first.seller().equals("Some_One") && first.seconds() == 7200 && Math.round(first.each()) == 17333);
        check(view.listings().get(1).seconds() == 0 && view.listings().get(2).price() == 1_000_000_000_000L && view.listings().get(2).seconds() == 5 * 86400);
        var stack = net.minecraft.world.item.ItemStack.EMPTY;
        var found = new ArrayList<AuctionView.Listing>();
        for (long price : new long[]{100, 120, 110, 90, 5000}) found.add(new AuctionView.Listing("a", stack, 1, price, "s", price + "m", action("p" + price)));
        found.add(new AuctionView.Listing("a", stack, 10, 500, "s", "2d", action("many")));
        var prices = AuctionPanels.Prices.of(found);
        check(prices.cheapest() == 50 && prices.usual() == 105 && prices.average() == 94 && prices.left() == 1 && prices.units() == 15 && prices.today() == 4);
        check(prices.cheap().getFirst().count() == 10 && prices.recent().getFirst().price() == 90 && AuctionPanels.Prices.of(List.of()) == null);
        check(AuctionPanels.gems(17333.3).equals("17,333") && AuctionPanels.gems(2.5).equals("2.5") && AuctionPanels.gems(3).equals("3") && AuctionPanels.gems(1e12).equals("1T") && AuctionPanels.gems(1.25e9).equals("1.25B") && AuctionPanels.gems(3e8).equals("300M"));
        // On every usual window the lists stay on the screen and off the menu.
        int shown = 0, with = 0;
        for (int[] window : new int[][]{{1920, 1080}, {1905, 1017}, {2560, 1440}, {3840, 2160}, {1366, 768}, {1280, 720}, {854, 480}, {1600, 900}, {2560, 1080}, {1440, 900}})
            for (int scale = 1; scale <= Math.min(window[0] / 320, window[1] / 240); scale++) {
                int width = Math.ceilDiv(window[0], scale), height = Math.ceilDiv(window[1], scale);
                var layout = AuctionPanels.layout(Math.min(78, (height - 163) / 2), width, height, scale);
                if (layout == null) { System.out.println("No room at " + window[0] + "x" + window[1] + " scale " + scale); continue; }
                shown++;
                double z = layout.zoom();
                var menu = layout.menu();
                // As much room on the left as on the right.
                double left = Math.min(menu.left(), layout.cheapest().x() * z), past = layout.history() == null ? left : layout.history().x() * z, right = Math.max((layout.item().x() + layout.item().w()) * z, (layout.newest().x() + layout.newest().w()) * z);
                // The history counts as well.
                check(Math.abs(past - (width - right)) <= 2.5);
                if (layout.history() != null) with++;
                check(menu.top() >= 12 || menu.top() == Math.min(78, (height - 163) / 2));
                check(Math.abs(z * scale - Math.rint(z * scale)) < 1e-9);
                for (var box : java.util.stream.Stream.of(layout.cheapest(), layout.newest(), layout.item(), layout.history()).filter(Objects::nonNull).toList()) {
                    check(box.x() * z >= 0 && box.y() * z >= 0 && (box.x() + box.w()) * z <= width + 0.01 && (box.y() + box.h()) * z <= height + 0.01);
                    check((box.x() + box.w()) * z <= menu.left() || box.x() * z >= menu.right() || (box.y() + box.h()) * z <= menu.top() || box.y() * z >= menu.bottom());
                }
                check(AuctionPanels.Layout.rows(layout.cheapest()) >= 2 && AuctionPanels.Layout.rows(layout.newest()) >= 2);
            }
        System.out.println(shown + " window sizes fit, " + with + " with the history beside the menu");
        history(stack, view);
        repaired();
        var mine = AuctionView.read(browse(Component.empty().append(glyph("\ue007", action("browse"), "ʙʀᴏᴡꜱᴇ")).append(row("149,999", "Map Chisel", "Listed 4m ago - click to take back", 1, "m1")).append(row("449,999", "Unstable Core Lv. I x3", "Listed just now - click to take back", 3, "m2"))));
        check(mine.listings().size() == 2 && mine.listings().getFirst().name().equals("Map Chisel") && mine.listings().getFirst().seconds() == 240 && mine.listings().getFirst().own() && mine.listings().getLast().seconds() == 0 && mine.listings().getLast().name().equals("Unstable Core Lv. I"));
    }
    static AuctionHistory.Own own(String name, int count, long price) { return own(name, count, price, 0); }
    static AuctionHistory.Own own(String name, int count, long price, long time) { return new AuctionHistory.Own(name, count, price, 0, net.minecraft.world.item.ItemStack.EMPTY, time); }
    /** What earlier versions did to the file, and what is left of it after the repair. */
    static void repaired() {
        var none = net.minecraft.world.item.ItemStack.EMPTY;
        var book = new AuctionHistory.Book();
        check(!book.repair());
        for (int copy = 0; copy < 4; copy++) {
            book.trades.add(new AuctionHistory.Trade(true, "Core", 1, 150, 900, none, List.of(), true));
            book.trades.add(new AuctionHistory.Trade(true, "Core", 1, 130, 800, none, List.of(), true));
            book.trades.add(new AuctionHistory.Trade(true, AuctionHistory.UNKNOWN, 1, 130, 800, none, List.of(), true));
            book.trades.add(new AuctionHistory.Trade(true, "Bomb", 1, 250, 700, none, List.of(), false));
            book.trades.add(new AuctionHistory.Trade(true, "Core", 1, 130, 600, none, List.of(), true));
            book.trades.add(new AuctionHistory.Trade(false, "Bomb", 1, 200, 500, none, List.of(), false));
        }
        book.trades.add(0, new AuctionHistory.Trade(false, "Bomb", 1, 200, 550, none, List.of(), false));
        // This one is still for sale.
        book.listed.add(own("Core", 1, 150));
        check(book.repair() && book.listed.isEmpty() && !book.repair());
        check(book.trades.stream().map(t -> t.name() + t.price() + "@" + t.time()).toList().equals(List.of("Core130@800", "Bomb250@700", "Bomb200@550", "Bomb200@500")));
        // Two alike that were bought at different times both stay, and reading the listings again sells nothing.
        check(book.all(List.of(own("Core", 1, 150, 300)), 0, 1000).isEmpty() && book.listed.getFirst().time() == 300);
        // Something turns up again that was put up before it was called sold.
        long hour = 3_600_000;
        var shop = new AuctionHistory.Book();
        shop.all(List.of(own("Core", 1, 150, hour)), 0, 2 * hour);
        check(shop.all(List.of(), 0, 3 * hour).size() == 1 && shop.all(List.of(own("Core", 1, 150, hour + 5)), 0, 4 * hour).isEmpty() && shop.trades.isEmpty() && shop.listed.size() == 1);
        // The time of the message is more exact than the one on the page, and the sale takes the listing away.
        shop.listed(700, 5 * hour);
        check(shop.some(List.of(own("Drift", 2, 700, 5 * hour - 9000))) && shop.listed.getLast().time() == 5 * hour && shop.listed.getLast().name().equals("Drift"));
        shop.sold(700, 6 * hour);
        check(shop.listed.size() == 1 && shop.trades.getFirst().title().equals("Drift x2") && !shop.trades.getFirst().late());
    }
    static void history(net.minecraft.world.item.ItemStack none, AuctionView view) {
        check(view.used() == -1);
        check(AuctionHistory.amount("\ua455 Your item sold for \ua45b25,000.") == 25000 && AuctionHistory.amount("sold for \ua45b7,000") == 7000 && AuctionHistory.amount("sold for 1.2M.") == -1 && AuctionHistory.amount("nothing") == -1);
        var book = new AuctionHistory.Book();
        var core = own("Unstable Core Lv. I", 1, 99000);
        var candy = own("Pet Candy", 4, 99000);
        // The same page twice does not make more listings of it, but the same thing listed twice does.
        check(book.some(List.of(core, candy)) && !book.some(List.of(core, candy)) && book.listed.size() == 2);
        check(book.some(List.of(core, core)) && book.listed.size() == 3);
        // Three listings had this price, and not all were the same item.
        book.sold(99000, 5);
        check(book.trades.getFirst().unsure() && book.listed.size() == 2);
        // Afterwards both cores are still there, so it was the candy.
        check(book.all(List.of(core, core), 0, 5).isEmpty() && !book.trades.getFirst().unsure() && book.trades.getFirst().title().equals("Pet Candy x4") && book.trades.getFirst().each() == 24750);
        book.sold(99000, 6);
        check(!book.trades.getFirst().unsure() && book.trades.getFirst().name().equals("Unstable Core Lv. I") && book.listed.size() == 1);
        book.sold(123, 7);
        check(book.trades.getFirst().name().equals(AuctionHistory.UNKNOWN) && book.listed.size() == 1);
        book.bought("Unstable Core Lv. I", 1, 60000, none, 8);
        book.bought("Unstable Core Lv. II", 3, 300000, none, 9);
        book.bought("Unstable Corer", 1, 5, none, 10);
        check(book.buys("Unstable Core").size() == 2 && book.buys("unstable core lv. i").size() == 1 && book.buys("Unstable Core Lv. I").getFirst().price() == 60000 && book.buys("Core").isEmpty() && book.buys("").isEmpty());
        check(AuctionHistory.average(book.buys("Unstable Core")) == 90000);
        // What is gone was sold, unless the player took it back.
        var shop = new AuctionHistory.Book();
        check(shop.all(List.of(core, core, candy), 0, 1).isEmpty() && shop.trades.isEmpty() && shop.listed.size() == 3);
        var sold = shop.all(List.of(core, candy), 0, 2);
        check(sold.size() == 1 && sold.getFirst().sold() && sold.getFirst().late() && sold.getFirst().price() == 99000 && shop.trades.equals(sold) && shop.all(List.of(core, candy), 0, 3).isEmpty());
        check(shop.canceled(candy) && !shop.canceled(own("Other", 1, 5)) && shop.all(List.of(core), 0, 4).isEmpty());
        check(shop.all(List.of(), 1, 5).isEmpty() && shop.trades.size() == 1);
        // A new listing has no name until its page is seen. It may be gone before that.
        shop.listed(500, 5);
        shop.listed(700, 5);
        check(shop.some(List.of(own("Drift", 2, 500))) && shop.listed.size() == 2 && shop.listed.getLast().name().equals("Drift"));
        check(shop.all(List.of(own("Drift", 2, 500)), 0, 6).getFirst().name().equals(AuctionHistory.UNKNOWN) && shop.listed.size() == 1);
        // Another price or another way to write the name is not a sale.
        check(shop.all(List.of(own("Drift", 2, 450)), 0, 7).isEmpty() && shop.all(List.of(own("Drift Lv. I", 2, 450)), 0, 8).isEmpty() && !shop.some(List.of(own("Drift", 2, 450))));
        // One was sold and the same thing put up again for more.
        shop.listed(900, 8);
        check(shop.all(List.of(own("Drift Lv. I", 2, 900)), 0, 9).getFirst().price() == 450);
        for (int i = 0; i < 600; i++) book.bought("a", 1, i + 1, none, i);
        check(book.trades.size() == AuctionHistory.Book.MOST && book.trades.getFirst().price() == 600);
    }
    static void fail(Object reason) { throw new AssertionError(reason); }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var target = action("a");
        var sort = action("b");
        var listing = action("c");
        var auction = browse(glyph("\ue00b", target, null).append(glyph("\ue00d", sort, "Sort: Newest first"))
                .append(glyph("\ue01a", listing, "Buy Map Chisel")));
        check(AuctionControls.auctionMenu(auction));
        check(AuctionControls.searchLink(auction).equals(target));
        check(AuctionControls.searchLink(browse(glyph("\ue00b", target, null).append(glyph("\ue00d", sort, null)))) == null);
        check(AuctionControls.searchLink(browse(glyph("\ue000", target, "Search or filter...").append(glyph("\ue000", sort, "Search")))) == null);
        check(AuctionControls.searchLink(browse(glyph("Search or ", target, null).append(glyph("filter...", target, null)))).equals(target));
        check(AuctionControls.namesSearch("\u00a7aꜱᴇᴀʀᴄʜ ᴏʀ ꜰɪʟᴛᴇʀ…"));

        var query = AuctionSearch.class.getDeclaredField("query");
        query.setAccessible(true);
        query.set(null, "Map Chisel");
        int[] clicked = {0, 0};
        var menu = new Form();
        for (int i = 0; i < 2; i++) AuctionSearch.handleDialog(menu, auction, event -> {
            check(event.equals(target)); clicked[0]++;
        }, AuctionCheck::fail);
        check(clicked[0] == 1 && query.get(null).equals("Map Chisel"));

        var screen = new Form();
        var name = Component.literal("Search");
        var box = screen.widget(new EditBox(null, 200, 20, name));
        var inputs = new ArrayList<Input>();
        inputs.add(new Input("text", new TextInput(200, name, true, "", 128, Optional.empty())));
        for (String option : List.of("Weapon Type", "Req Level")) {
            inputs.add(new Input(option, new SingleOptionInput(200, List.of(new SingleOptionInput.Entry("all", Optional.empty(), true)), Component.literal(option), true)));
            screen.widget(Button.builder(Component.literal(option + ": All"), b -> fail(option)).build());
        }
        screen.widget(Button.builder(Component.literal("Cancel"), b -> fail("Cancel")).build());
        screen.widget(Button.builder(name, b -> { check(box.getValue().equals("Map Chisel")); clicked[1]++; }).build());
        var searchForm = dialog("Search the Auction House", inputs, List.of(), "Search", "Cancel");
        for (int i = 0; i < 2; i++) AuctionSearch.handleDialog(screen, searchForm, AuctionCheck::fail, AuctionCheck::fail);
        check(clicked[1] == 1 && query.get(null) == null);
        query.set(null, "Another item");
        AuctionSearch.handleDialog(screen, dialog("Search players", inputs, List.of(), "Search"), AuctionCheck::fail, AuctionCheck::fail);
        check(clicked[1] == 1 && box.getValue().equals("Map Chisel"));
        var otherAction = Optional.<ClickEvent>of(new ClickEvent.CopyToClipboard("test"));
        check(AuctionSearch.permitDialogAction(null, otherAction));
        var alternative = new Form();
        alternative.widget(new EditBox(null, 200, 20, name));
        alternative.widget(Button.builder(name, b -> {
            check(AuctionSearch.permitDialogAction(null, Optional.of(target)));
            check(!AuctionSearch.permitDialogAction(null, otherAction));
        }).build());
        int[] notices = {0};
        AuctionSearch.handleDialog(alternative, searchForm, AuctionCheck::fail, message -> notices[0]++);
        check(notices[0] == 1 && AuctionSearch.permitDialogAction(null, otherAction));
        lists();
        System.out.println("PASS: auction artwork and search links, ambiguous controls, exact search form, untouched filters single submission, listings, prices and the places of the lists.");
    }
}
