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
        check(AuctionSearch.permitDialogAction(otherAction));
        var alternative = new Form();
        alternative.widget(new EditBox(null, 200, 20, name));
        alternative.widget(Button.builder(name, b -> {
            check(AuctionSearch.permitDialogAction(Optional.of(target)));
            check(!AuctionSearch.permitDialogAction(otherAction));
        }).build());
        int[] notices = {0};
        AuctionSearch.handleDialog(alternative, searchForm, AuctionCheck::fail, message -> notices[0]++);
        check(notices[0] == 1 && AuctionSearch.permitDialogAction(otherAction));
        System.out.println("PASS: auction artwork and search links, ambiguous controls, exact search form, untouched filters and single submission.");
    }
}
