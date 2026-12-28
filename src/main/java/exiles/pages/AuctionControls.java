package exiles.pages;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;

/** Recognize the search control in the server's styled auction menu. */
final class AuctionControls {
    private static final Set<String> NAMES = Set.of("search", "search or filter", "search filter",
            "search listings", "search auctions", "search the auction house", "search items",
            "search and filter", "click to search", "filter listings");

    static boolean namesSearch(String raw) {
        return raw.lines().map(AuctionSearch::label).anyMatch(line -> NAMES.contains(line)
                || line.startsWith("search or filter ") || line.startsWith("left click to search")
                || line.startsWith("click to search for "));
    }

    static boolean auctionArtwork(Component text) {
        return text.visit((style, part) -> auctionFont(style) ? Optional.of(true) : Optional.empty(),
                false, Style.EMPTY).orElse(false);
    }

    private static boolean auctionFont(Style style) {
        return style.getFont() instanceof FontDescription.Resource font
                && font.id().toString().equals("minebounds:auction_dialog");
    }

    static List<Component> text(Dialog dialog) {
        var parts = new ArrayList<Component>();
        parts.add(dialog.common().title());
        for (var body : dialog.common().body()) {
            if (body instanceof PlainMessage message) parts.add(message.contents());
            if (body instanceof ItemBody item) item.description().ifPresent(d -> parts.add(d.contents()));
        }
        return parts;
    }

    static boolean auctionMenu(Dialog dialog) {
        return AuctionSearch.label(dialog.common().computeExternalTitle().getString()).contains("auction")
                || text(dialog).stream().anyMatch(c -> auctionArtwork(c)
                        || AuctionSearch.label(c.getString()).contains("auction house"));
    }

    static ClickEvent searchLink(Dialog dialog) {
        Map<ClickEvent, StringBuilder> captions = new LinkedHashMap<>();
        var filterRow = new LinkedHashSet<ClickEvent>();
        var sortLinks = new LinkedHashSet<ClickEvent>();
        for (var component : text(dialog)) {
            component.visitWithoutResult((style, part) -> {
                var event = style.getClickEvent();
                if (event instanceof ClickEvent.Custom || event instanceof ClickEvent.RunCommand
                        || event instanceof ClickEvent.ShowDialog) {
                    var words = captions.computeIfAbsent(event, ignored -> new StringBuilder());
                    words.append(part);
                    if (auctionFont(style) && part.chars().anyMatch(c -> c >= 0xe00b && c <= 0xe00d)) filterRow.add(event);
                    if (style.getHoverEvent() instanceof HoverEvent.ShowText hover) {
                        String tip = hover.value().getString();
                        if (namesSearch(tip)) words.append("\nsearch or filter\n");
                        if (tip.lines().map(AuctionSearch::label).anyMatch(s -> s.equals("sort") || s.startsWith("sort "))) sortLinks.add(event);
                    }
                }
                return Optional.empty();
            }, Style.EMPTY);
        }
        ClickEvent match = null;
        for (var entry : captions.entrySet()) {
            boolean search = namesSearch(entry.getValue().toString());
            if (entry.getKey() instanceof ClickEvent.ShowDialog open && open.dialog().isBound()) {
                search |= AuctionSearch.label(open.dialog().value().common().title().getString()).equals("search the auction house");
            }
            if (search) {
                if (match != null) return null;
                match = entry.getKey();
            }
        }
        if (match != null) return sortLinks.contains(match) ? null : match;
        // In this pack these three hit-area glyphs occur only on the search/sort row.
        // Require two distinct row actions and positive identification of the sort control.
        if (filterRow.size() == 2 && filterRow.stream().filter(sortLinks::contains).count() == 1) {
            return filterRow.stream().filter(action -> !sortLinks.contains(action)).findFirst().orElse(null);
        }
        return null;
    }
}
