package exiles.items;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.combat.CombatHud;
import exiles.combat.LootDisplay;
import exiles.map.MapScreen;
import exiles.pages.ItemWiki;
import exiles.pages.MineBoundsWorld;
import exiles.pins.MapSupport;
import exiles.pins.Places;
import exiles.timers.PanelGrab;
import exiles.timers.PanelSize;
import exiles.timers.Settings;
import exiles.timers.TimerHud;
import exiles.timers.TimerPlace;
import exiles.timers.UtilitySettingsScreen;
import exiles.timers.mixin.HoveredSlotAccess;
import exiles.timers.mixin.MouseShade;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.client.keymapping.v1.*;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;

/** The searchable list of every item beside the inventory, and the panel that explains the item you click. */
public final class ItemBrowser {
    /** Something on the list or the panel that reacts to the mouse. */
    private record Hit(double x, double y, double w, double h, String item, List<Component> tip, Runnable click, Runnable pin) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private record Grid(int x, int y, int columns, int rows) {
        int width() { return columns * CELL; }
        boolean contains(double mx, double my) { return mx >= x - 3 && my >= 0; }
    }
    private record Box(int x, int y, int w, int h) {}
    /** Where drawing happens. The panel is drawn from 0, 0 at its own size. */
    private record View(int x, int y, double zoom) {
        boolean over(Hit hit, GuiGraphicsExtractor g) { return hit.contains((g.mouseX() - x) / zoom, (g.mouseY() - y) / zoom); }
        void put(Hit hit) { hits.add(new Hit(x + hit.x() * zoom, y + hit.y() * zoom, hit.w() * zoom, hit.h() * zoom, hit.item(), hit.tip(), hit.click(), hit.pin())); }
    }
    private static final View WHOLE = new View(0, 0, 1);
    private static final int CELL = 18, PANEL = 190, TABS = 20, MOST_COLUMNS = 16;
    private static final int TITLE = 0xFF86DACE, TEXT = CraftHud.TEXT, DIM = CraftHud.DIM, EDGE = 0xFF66CABB, BACK = 0xF2131B21, BOX = 0xFF1E2A31;

    private static KeyMapping recipeKey;
    private static Screen screen;
    private static EditBox search;
    private static final List<Hit> hits = new ArrayList<>();
    private static Hit hover;
    private static String query = "", results;
    private static List<ItemBook.Item> found = ItemBook.SORTED;
    private static int page, pages = 1;
    private static Grid grid;
    private static TimerHud.Panel panel;
    private static Box body;
    private static View view = WHOLE;
    /** The panel's place and size while it is dragged. */
    private static Settings.Card card = Settings.Card.NORMAL;
    private static PanelGrab grab;
    private static String shown;
    /** The items clicked through inside the panel, starting with the one that opened it. */
    private static final List<String> trail = new ArrayList<>();
    private static final int MOST_TABS = 8;
    private static int scroll, content, pressed = -1;

    private ItemBrowser() {}

    public static void register(KeyMapping.Category category) {
        recipeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.itemrecipe", InputConstants.KEY_R, category), KeyMappingContext.IN_SCREEN);
        ScreenEvents.AFTER_INIT.register((mc, opened, width, height) -> {
            if (!(opened instanceof AbstractContainerScreen<?>) || opened instanceof CreativeModeInventoryScreen || !CombatHud.on(mc) || !wanted(opened)) return;
            screen = opened;
            grid = null;
            panel = null;
            body = null;
            hover = null;
            hits.clear();
            pressed = -1;
            grab = null;
            card = Settings.active.card();
            search = new EditBox(mc.font, 0, 0, 100, 16, Component.literal("Search items"));
            search.setMaxLength(64);
            search.setHint(Component.literal("Search, @kind, #about"));
            search.setValue(query);
            search.setResponder(value -> { if (!value.equals(query)) { query = value; page = 0; } });
            ScreenEvents.remove(opened).register(s -> { if (screen == s) { store(); search.setFocused(false); screen = null; } });
            ScreenEvents.beforeExtract(opened).register((s, g) -> {
                // The slots under the panel must not light up or show their tooltips.
                if (!ItemWiki.covers(s) && covers(g.mouseX(), g.mouseY())) ((MouseShade) g).exilesShade(true);
            });
            // Draws after the menu but before the tooltips, so those stay on top.
            ScreenEvents.afterForeground(opened).register((s, g) -> { ((MouseShade) g).exilesShade(false); draw(s, mc, g); });
            ScreenKeyboardEvents.allowKeyPress(opened).register((s, event) -> {
                if (ItemWiki.covers(s) || grid == null && panel == null) return true;
                if (search.isFocused()) {
                    if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) search.setFocused(false);
                    else search.keyPressed(event);
                    return false;
                }
                if (s.getFocused() instanceof EditBox) return true;
                if (event.key() == InputConstants.KEY_ESCAPE && shown != null) { close(); return false; }
                if (recipeKey.matches(event) && !event.repeat()) {
                    String id = hovered(s);
                    if (id == null) id = ItemBook.of(ItemWiki.hoveredStack(s, mc));
                    if (id != null) { show(id, underMouse(s)); return false; }
                }
                return true;
            });
            ScreenKeyboardEvents.allowCharType(opened).register((s, event) -> {
                if (ItemWiki.covers(s) || !search.isFocused()) return true;
                search.charTyped(event);
                return false;
            });
            ScreenMouseEvents.allowMouseClick(opened).register((s, event) -> {
                pressed = -1;
                if (ItemWiki.covers(s)) return true;
                boolean ours = click(event);
                if (ours) pressed = event.button();
                return !ours;
            });
            ScreenMouseEvents.allowMouseDrag(opened).register((s, event, dx, dy) -> {
                if (pressed == -1 || pressed != event.button()) return true;
                if (grab != null) drag(s, event.x(), event.y());
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(opened).register((s, event) -> {
                if (pressed == -1 || pressed != event.button()) return true;
                pressed = -1;
                store();
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(opened).register((s, x, y, h, v) -> {
                if (ItemWiki.covers(s)) return true;
                if (panel != null && panel.contains(x, y)) { scroll -= (int) Math.round(v * 20); return false; }
                if (grid == null || !grid.contains(x, y)) return true;
                turn(v > 0 ? -1 : 1);
                return false;
            });
        });
    }
    private static boolean wanted(Screen opened) {
        var cfg = Settings.active;
        return cfg.enabled(Settings.Feature.ITEM_BROWSER) && (opened instanceof InventoryScreen || cfg.enabled(Settings.Feature.BROWSER_IN_MENUS));
    }

    /** A dragged panel keeps its distance to the top and to the nearer side, whatever the height of its contents. */
    private static void drag(Screen s, double x, double y) {
        if (panel == null) return;
        if (grab.resizing()) { card = new Settings.Card(card.place(), grab.sizeByWidth(x)); return; }
        int tabs = PanelSize.scaled(TABS, panel.size()), width = panel.width();
        int left = Math.clamp(Math.round(x - grab.grabX()), Math.min(tabs + 2, s.width - width), s.width - width);
        int top = Math.clamp(Math.round(y - grab.grabY()), 0, Math.max(0, s.height - panel.height() - 8));
        boolean right = left + width / 2 > s.width / 2;
        card = new Settings.Card(new TimerPlace(right ? "top-right" : "top-left", right ? s.width - left - width : left, top), card.size());
    }
    private static void store() {
        grab = null;
        if (card.equals(Settings.active.card())) return;
        try { Settings.active.withCard(card).save(); }
        catch (IOException e) { say("Could not save where the item card is."); }
    }
    /** Without a place of its own, the panel sits against the list or the menu at its right. */
    private static String corner() { return card.place() == null ? "top-right" : card.place().corner(); }

    /** True when the panel or one of its tabs is at this spot. */
    private static boolean covers(double x, double y) {
        return panel != null && (grab != null || panel.contains(x, y) || PanelGrab.onHandle(panel, corner(), x, y) || hits.stream().anyMatch(hit -> hit.contains(x, y)));
    }
    /** True where the list or the panel is on this screen. */
    static boolean blocks(Screen current, double x, double y) { return current == screen && (covers(x, y) || grid != null && grid.contains(x, y)); }
    static void unfocus() { if (search != null) search.setFocused(false); }
    /** True while the mouse is on the panel, so the menu below must ignore it. */
    public static boolean underMouse(Screen current) {
        if (current != screen || panel == null) return false;
        var mc = Minecraft.getInstance();
        return covers(mc.mouseHandler.getScaledXPos(mc.getWindow()), mc.mouseHandler.getScaledYPos(mc.getWindow()));
    }

    /** The listed item under the mouse, or null. */
    public static String hovered(Screen current) { return current == screen && hover != null && !ItemWiki.covers(current) ? hover.item() : null; }

    private static void turn(int by) { page = Math.floorMod(page + by, pages); }
    /** An item clicked inside the panel gets a tab to go back to. Any other one starts over. */
    private static void show(String id, boolean inside) {
        if (!inside || shown == null) trail.clear();
        if (!trail.contains(id)) trail.add(id);
        if (trail.size() > MOST_TABS) trail.remove(1);
        if (id.equals(shown)) return;
        shown = id;
        scroll = 0;
    }
    private static void close() { shown = null; panel = null; body = null; trail.clear(); }

    private static boolean click(MouseButtonEvent event) {
        boolean inPanel = panel != null && panel.contains(event.x(), event.y());
        if (!inPanel && grid != null && search.isMouseOver(event.x(), event.y())) {
            search.setFocused(true);
            if (event.isRightMouse()) search.setValue("");
            else search.onClick(event, false);
            return true;
        }
        search.setFocused(false);
        if (panel != null && event.isLeftMouse() && (grab = PanelGrab.handle(panel, corner(), event.x(), event.y())) != null) return true;
        // Later hits are drawn on top.
        for (int i = hits.size() - 1; i >= 0; i--) {
            var hit = hits.get(i);
            if (!hit.contains(event.x(), event.y())) continue;
            var run = event.isLeftMouse() ? hit.click() : event.isRightMouse() ? hit.pin() : null;
            if (run != null) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
                run.run();
                return true;
            }
            break;
        }
        // Every empty part of the panel moves it.
        if (inPanel && event.isLeftMouse()) grab = PanelGrab.body(panel, event.x(), event.y());
        return inPanel || grid != null && grid.contains(event.x(), event.y());
    }

    // ---- Drawing. Everything clickable is added to hits as it is drawn. ----

    private static void draw(Screen s, Minecraft mc, GuiGraphicsExtractor g) {
        if (s != screen) return;
        hits.clear();
        var access = (HoveredSlotAccess) s;
        int left = access.exilesLeft(), right = left + access.exilesWidth();
        // Active effects are drawn beside the inventory.
        if (s instanceof InventoryScreen inventory && inventory.showsActiveEffects() && !mc.player.getActiveEffects().isEmpty())
            right += s.width - right - 2 >= 120 ? 122 : 34;
        grid = layout(s.width, s.height, right + 6);
        g.nextStratum();
        if (grid != null) grid(g, mc.font);
        else search.setFocused(false);
        panel = shown == null ? null : place(s.width, s.height, left, right, access.exilesWidth());
        if (panel != null) {
            g.nextStratum();
            view = new View(panel.left(), panel.top(), panel.size() / 100.0);
            panel.draw(g, () -> panel(g, mc));
            view = WHOLE;
            boolean ready = grab == null ? PanelGrab.onHandle(panel, corner(), g.mouseX(), g.mouseY()) : grab.resizing();
            PanelGrab.drawHandle(g, panel, corner(), ready ? PanelGrab.READY : PanelGrab.CHOSEN);
            if (grab != null && grab.resizing()) PanelGrab.drawSize(g, mc.font, panel, s.width, s.height);
        }

        int mx = g.mouseX(), my = g.mouseY();
        hover = null;
        if (ItemWiki.covers(s) || grab != null) return;
        if (panel != null && PanelGrab.onHandle(panel, corner(), mx, my)) {
            g.setComponentTooltipForNextFrame(mc.font, List.of(Component.literal("Drag to resize")), mx, my);
            return;
        }
        for (int i = hits.size() - 1; i >= 0 && hover == null; i--) if (hits.get(i).contains(mx, my)) hover = hits.get(i);
        if (hover == null) return;
        if (hover.item() != null) g.setComponentTooltipForNextFrame(mc.font, tooltip(hover, mc), mx, my);
        else if (!hover.tip().isEmpty()) g.setComponentTooltipForNextFrame(mc.font, hover.tip(), mx, my);
    }
    /** Null when there is no room beside the menu. Leaves space for the panel on wide screens. */
    static Grid layout(int width, int height, int left) {
        int space = width - 4 - left, reserved = space - PANEL - TABS - 8;
        int columns = Math.min(MOST_COLUMNS, (reserved >= 8 * CELL ? reserved : space) / CELL), rows = (height - 48) / CELL;
        return columns < 4 || rows < 3 ? null : new Grid(width - 4 - columns * CELL, 24, columns, rows);
    }
    private static TimerHud.Panel place(int width, int height, int left, int right, int menuWidth) {
        int size = PanelSize.fit(card.size(), PANEL + TABS + 6, 118, width, height);
        int w = PanelSize.scaled(PANEL, size), tabs = PanelSize.scaled(TABS, size);
        int tall = Math.min((height - 12) * 100 / size, 50 + Math.max(content, 60));
        if (card.place() != null)
            return new TimerHud.Panel(Math.max(tabs + 2, card.place().left(w, width)), card.place().top(PanelSize.scaled(tall, size) + 8, height), PANEL, tall, size);
        int edge = grid == null ? width - 4 : grid.x() - 6;
        int x = edge - w;
        // Cover the menu only when neither side has room.
        if (x - tabs < right && left - 6 - w - tabs >= 0 && left == (width - menuWidth) / 2) x = left - 6 - w;
        return new TimerHud.Panel(Math.max(tabs + 2, x), 4, PANEL, tall, size);
    }

    private static void grid(GuiGraphicsExtractor g, Font font) {
        if (!query.equals(results)) { results = query; found = ItemBook.search(query); }
        int size = grid.columns() * grid.rows();
        pages = Math.max(1, Math.ceilDiv(found.size(), size));
        page = Math.clamp(page, 0, pages - 1);
        int x = grid.x(), width = grid.width();
        button(g, font, x, 4, 16, "<", "Previous page", () -> turn(-1));
        button(g, font, x + width - 16, 4, 16, ">", "Next page", () -> turn(1));
        g.centeredText(font, (page + 1) + " / " + pages, x + width / 2, 8, TEXT);
        if (found.isEmpty()) g.centeredText(font, "No items found", x + width / 2, 40, DIM);
        for (int i = 0; i < size && page * size + i < found.size(); i++) {
            var item = found.get(page * size + i);
            int cx = x + i % grid.columns() * CELL, cy = grid.y() + i / grid.columns() * CELL;
            if (item.id().equals(shown)) g.fill(cx, cy, cx + CELL, cy + CELL, 0x8066CABB);
            item(g, cx + 1, cy + 1, item.id());
            if (CraftPins.get(item.id()) != null) g.fill(cx + 13, cy + 1, cx + 17, cy + 5, 0xFFFFDA87);
        }
        int y = screen.height - 20;
        search.setX(x);
        search.setY(y);
        if (search.getWidth() != width - 20) {
            search.setWidth(width - 20);
            search.setHint(Component.literal(font.plainSubstrByWidth("Search, @kind, #about", width - 28)));
        }
        search.extractRenderState(g);
        button(g, font, x + width - 16, y, 16, "⚙", "Item list settings", () -> {
            var mc = Minecraft.getInstance();
            mc.player.closeContainer();
            mc.gui.setScreen(UtilitySettingsScreen.items());
        });
    }
    /** An item icon that opens the panel, or pins the craft with a right-click. */
    private static void item(GuiGraphicsExtractor g, int x, int y, String id) {
        boolean inside = body != null;
        item(g, x, y, new Hit(x - 1, y - 1, CELL, CELL, id, List.of(), () -> show(id, inside), () -> pin(id)));
    }
    private static void item(GuiGraphicsExtractor g, int x, int y, Hit hit) {
        if (body != null && !add(hit)) return;
        if (body == null) view.put(hit);
        if (view.over(hit, g)) g.fill(x, y, x + 16, y + 16, 0x60FFFFFF);
        ItemBook.icon(g, hit.item(), x, y);
    }
    /** Keeps only the part of the panel's contents that is scrolled into view. */
    private static boolean add(Hit hit) {
        double top = Math.max(hit.y(), body.y()), bottom = Math.min(hit.y() + hit.h(), body.y() + body.h());
        if (bottom <= top) return false;
        view.put(new Hit(hit.x(), top, hit.w(), bottom - top, hit.item(), hit.tip(), hit.click(), hit.pin()));
        return true;
    }
    private static void button(GuiGraphicsExtractor g, Font font, int x, int y, int width, String label, String tip, Runnable click) {
        var hit = new Hit(x, y, width, 16, null, tip.isEmpty() ? List.of() : List.of(Component.literal(tip)), click, null);
        view.put(hit);
        boolean over = view.over(hit, g);
        g.fill(x, y, x + width, y + 16, over ? EDGE : 0xFF34454D);
        g.fill(x + 1, y + 1, x + width - 1, y + 15, over ? 0xFF2C4048 : BOX);
        g.centeredText(font, label, x + width / 2, y + 4, TEXT);
    }
    private static void pin(String id) { say(CraftPins.toggle(id)); }
    static void say(String message) {
        var player = Minecraft.getInstance().player;
        if (player != null && !message.isEmpty()) player.sendSystemMessage(Component.literal(message));
    }

    private static List<Component> tooltip(Hit hit, Minecraft mc) {
        String id = hit.item();
        var item = ItemBook.ITEMS.get(id);
        var lines = new ArrayList<Component>();
        lines.add(Component.literal(item.name()).withColor(item.color()));
        lines.add(Component.literal(item.subtitle() + (item.level() > 0 ? " · Level " + item.level() : "")).withColor(DIM));
        lines.add(Component.literal("\u00a0"));
        ItemTips.craftLines(id, exiles.combat.TipVisibility.RECIPE.visible(mc), exiles.combat.TipVisibility.NEEDED.visible(mc), mc, lines);
        lines.addAll(LootDisplay.sources(id));
        String hint = (hit.tip().isEmpty() ? "Click: details" : hit.tip().getFirst().getString()) + (ItemBook.RECIPES.containsKey(id) ? " · Right-click: " + (CraftPins.get(id) == null ? "pin craft" : "unpin") : "");
        lines.add(Component.literal(hint).withColor(0x7F9399));
        lines.add(Component.literal(ItemWiki.keyName(false) + ": wiki · " + ItemWiki.keyName(true) + ": auctions").withColor(0x7F9399));
        return lines;
    }

    private static void panel(GuiGraphicsExtractor g, Minecraft mc) {
        var font = mc.font;
        var item = ItemBook.ITEMS.get(shown);
        int x = 6, w = PANEL - 12, y = 0, tall = panel.fullHeight();
        g.fill(0, 0, PANEL, tall, BACK);
        g.fill(0, 0, PANEL, 2, EDGE);
        body = null;
        // The way back, as tabs down the left edge.
        int tab = y + 6;
        if (trail.size() > 1) for (var id : trail) {
            if (tab + CELL > tall) break;
            g.fill(1 - TABS, tab, 0, tab + CELL, id.equals(shown) ? BACK : 0xC01A242A);
            item(g, 3 - TABS, tab + 1, new Hit(2 - TABS, tab, CELL, CELL, id, List.of(Component.literal(id.equals(shown) ? "Open now" : "Click: back to this item")), () -> show(id, true), () -> pin(id)));
            tab += CELL + 1;
        }
        // Clicks on empty parts of the panel must not reach the list below it.
        view.put(new Hit(0, 0, PANEL, tall, null, List.of(), null, null));
        ItemBook.icon(g, shown, x, y + 7);
        g.text(font, cut(font, item.name(), w - 40), x + 21, y + 6, item.color(), true);
        g.text(font, cut(font, item.subtitle(), w - 40), x + 21, y + 17, DIM, false);
        button(g, font, PANEL - 20, y + 5, 16, "x", "Close", ItemBrowser::close);
        int by = y + 29;
        button(g, font, x, by, 34, "Wiki", "Open the wiki page", () -> ItemWiki.openItem(screen, mc, shown, false));
        button(g, font, x + 37, by, 52, "Auctions", "Search the auction house", () -> ItemWiki.openItem(screen, mc, shown, true));
        if (ItemBook.RECIPES.containsKey(shown)) {
            var pinned = CraftPins.get(shown);
            if (pinned == null) button(g, font, x + 92, by, w - 92, "Pin craft", "Track this craft on your screen", () -> pin(shown));
            else {
                button(g, font, x + 92, by, 36, "Unpin", "Stop tracking this craft", () -> pin(shown));
                button(g, font, x + 131, by, 12, "-", "One less", () -> say(CraftPins.amount(shown, pinned.amount() - 1)));
                g.centeredText(font, "" + pinned.amount(), x + 154, by + 4, 0xFFFFDA87);
                button(g, font, x + w - 12, by, 12, "+", "One more", () -> say(CraftPins.amount(shown, pinned.amount() + 1)));
            }
        }
        body = new Box(2, 48, PANEL - 4, tall - 50);
        scroll = Math.clamp(scroll, 0, Math.max(0, content - body.h()));
        g.enableScissor(body.x(), body.y(), body.x() + body.w(), body.y() + body.h());
        int end = contents(g, mc, item, x, body.y() - scroll, w);
        g.disableScissor();
        content = end + scroll - body.y() + 4;
        if (content > body.h()) {
            int bar = Math.max(12, body.h() * body.h() / content), at = body.y() + (body.h() - bar) * scroll / Math.max(1, content - body.h());
            g.fill(PANEL - 3, at, PANEL - 1, at + bar, EDGE);
        }
        body = null;
    }
    private static String cut(Font font, String text, int width) { return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - 6) + "…"; }

    private static int title(GuiGraphicsExtractor g, Font font, String text, int x, int y) {
        g.text(font, text, x, y + 5, TITLE, false);
        return y + 16;
    }
    private static int wrapped(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int w) {
        for (var line : font.split(text, w)) { g.text(font, line, x, y, TEXT, false); y += 10; }
        return y;
    }

    private static int contents(GuiGraphicsExtractor g, Minecraft mc, ItemBook.Item item, int x, int y, int w) {
        var font = mc.font;
        String id = item.id();
        var recipe = ItemBook.RECIPES.get(id);
        // What it does, two short values to a row.
        var stats = new ArrayList<>(item.stats());
        if (item.level() > 0) stats.addFirst(new ItemBook.Stat("Needs level", "" + item.level()));
        int half = (w - 4) / 2, column = 0;
        y += 2;
        for (var stat : stats) {
            boolean small = font.width(stat.label()) + 8 <= half && font.width(stat.value()) + 8 <= half;
            if (column == 1 && !small) { y += 25; column = 0; }
            int sx = x + column * (half + 4), sw = small ? half : w;
            var lines = font.split(Component.literal(stat.value()), sw - 8);
            int tall = 13 + 10 * lines.size();
            g.fill(sx, y, sx + sw, y + tall, BOX);
            g.text(font, stat.label(), sx + 4, y + 3, DIM, false);
            for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), sx + 4, y + 13 + 10 * i, TEXT, false);
            if (small && column == 0) column = 1;
            else { y += small ? 25 : tall + 2; column = 0; }
        }
        if (column == 1) y += 25;

        if (recipe != null) {
            y = title(g, font, recipe.title(), x, y);
            int tall = recipe.from().size() * CELL + 24 + (recipe.gems() > 0 ? 11 : 0);
            g.fill(x, y, x + w, y + tall, BOX);
            y += 2;
            for (var part : recipe.from()) {
                var hit = new Hit(x, y, w, CELL, part.id(), List.of(), () -> show(part.id(), true), () -> pin(part.id()));
                if (add(hit) && view.over(hit, g)) g.fill(x, y, x + w, y + CELL, 0x30FFFFFF);
                ItemBook.icon(g, part.id(), x + 4, y + 1);
                int have = Carried.count(part.id());
                String count = have + " / " + part.count();
                g.text(font, cut(font, ItemBook.name(part.id()), w - 40 - font.width(count)), x + 24, y + 5, ItemBook.ITEMS.get(part.id()).color(), false);
                g.text(font, count, x + w - 5 - font.width(count), y + 5, CraftHud.color(new CraftPlan.Part(part.id(), have, part.count())), false);
                y += CELL;
            }
            if (recipe.gems() > 0) {
                g.text(font, String.format(Locale.ROOT, "+ %,d gems", recipe.gems()), x + 24, y + 1, 0xFFFFDA87, false);
                y += 11;
            }
            g.fill(x + 4, y, x + w - 4, y + 1, 0xFF34454D);
            g.text(font, "=", x + 8, y + 7, DIM, false);
            ItemBook.icon(g, id, x + 20, y + 3);
            g.text(font, cut(font, item.name() + (recipe.makes() > 1 ? " ×" + recipe.makes() : ""), w - 46), x + 40, y + 7, item.color(), false);
            y += 22;
        }

        var offers = ItemBook.SHOPS.getOrDefault(id, List.of());
        var drops = LootDisplay.drops(id);
        if (!offers.isEmpty() || !drops.isEmpty() || recipe == null) {
            y = title(g, font, "Where to get it", x, y);
            for (var offer : offers) {
                int[] at = Places.merchant(offer.merchant());
                y = spot(g, mc, at == null ? null : new ItemBook.Spot(offer.merchant(), at[0], at[1], at[2]), offer.merchant() + " · " + offer.text(), x, y, w);
            }
            if (!drops.isEmpty()) {
                var text = Component.literal("Dropped by ").withColor(DIM);
                for (int i = 0; i < drops.size(); i++) {
                    if (i > 0) text.append(Component.literal(", ").withColor(DIM));
                    text.append(Component.literal(drops.get(i).mob()).withColor(drops.get(i).color()));
                }
                y = wrapped(g, font, text, x, y + 1, w) + 1;
                int places = MapScreen.dropping(item.name());
                if (places > 0 && MapSupport.own()) {
                    var hit = new Hit(x, y, w, 13, null, List.of(Component.literal("Open the map with every place that drops this")), () -> MapScreen.showDropping(item.name()), null);
                    if (add(hit)) g.fill(x, y, x + w, y + 13, view.over(hit, g) ? 0xFF2C4048 : BOX);
                    g.text(font, "Show on map · " + (places == 1 ? "1 place" : places + " places"), x + 4, y + 3, 0xFFFFDA87, false);
                    y += 15;
                }
            }
            if (offers.isEmpty() && drops.isEmpty())
                y = wrapped(g, font, Component.literal(item.source().isEmpty() ? "See its wiki page." : item.source()), x, y + 1, w);
        }

        var uses = ItemBook.USES.getOrDefault(id, List.of());
        if (!uses.isEmpty()) {
            y = title(g, font, "Needed for (" + uses.size() + ")", x, y);
            int columns = w / CELL;
            for (int i = 0; i < uses.size(); i++) item(g, x + 1 + i % columns * CELL, y + 1 + i / columns * CELL, uses.get(i));
            y += Math.ceilDiv(uses.size(), columns) * CELL;
        }

        if (recipe != null) {
            y = title(g, font, "Where to make it", x, y);
            var places = new ArrayList<ItemBook.Spot>();
            if (recipe.table()) places.addAll(ItemBook.TABLES);
            else {
                int[] at = Places.merchant(recipe.at());
                if (at != null) places.add(new ItemBook.Spot(recipe.at(), at[0], at[1], at[2]));
            }
            if (inWorld(mc)) places.sort(Comparator.comparingDouble(p -> distance(mc, p)));
            for (var place : places) y = spot(g, mc, place, place.name(), x, y, w);
        }
        return y;
    }

    /** A place with its distance and direction. A click sets it as the destination. */
    private static int spot(GuiGraphicsExtractor g, Minecraft mc, ItemBook.Spot place, String text, int x, int y, int w) {
        var font = mc.font;
        String far = "";
        if (place != null) {
            if (inWorld(mc)) {
                far = Math.round(distance(mc, place)) + " m   ";
                pointer(g, font, x + w - 6, y + 7, turn(place.x() + .5 - mc.player.getX(), place.z() + .5 - mc.player.getZ(), mc.player.getYRot()));
            }
            var hit = new Hit(x, y, w, 13, null, List.of(Component.literal("Click to set a waypoint"),
                    Component.literal(place.x() + ", " + place.y() + ", " + place.z()).withColor(DIM)), () -> go(place), null);
            if (add(hit) && view.over(hit, g)) g.fill(x, y, x + w, y + 13, 0x30FFFFFF);
        }
        g.text(font, far, x + w - 2 - font.width(far), y + 3, 0xFFFFDA87, false);
        g.text(font, cut(font, text, w - 8 - font.width(far)), x + 2, y + 3, TEXT, false);
        return y + 13;
    }
    private static boolean inWorld(Minecraft mc) { return mc.level.dimension() == Level.OVERWORLD && !MineBoundsWorld.lobby(mc.level); }
    private static double distance(Minecraft mc, ItemBook.Spot place) { return Math.hypot(place.x() + .5 - mc.player.getX(), place.z() + .5 - mc.player.getZ()); }
    /** Degrees to turn clockwise to face a place. Yaw 0 looks along +z. */
    static double turn(double dx, double dz, float yaw) {
        double turn = (Math.toDegrees(Math.atan2(-dx, dz)) - yaw) % 360;
        return turn < 0 ? turn + 360 : turn;
    }
    /** An arrow that turns with the player. */
    private static void pointer(GuiGraphicsExtractor g, Font font, int x, int y, double turn) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.toRadians(turn));
        g.text(font, "↑", -font.width("↑") / 2, -4, 0xFFFFDA87, false);
        g.pose().popMatrix();
    }
    private static void go(ItemBook.Spot place) {
        try { say(MapSupport.select(place.x() + "\t" + place.y() + "\t" + place.z() + "\t" + place.name())); }
        catch (RuntimeException e) { say("Could not set that waypoint."); }
    }
}
