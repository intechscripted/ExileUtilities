package exiles.timers;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.combat.CombatHud;
import exiles.combat.TipVisibility;
import exiles.items.CraftPins;
import exiles.map.MapBook;
import exiles.map.MapKeys;
import exiles.map.MapScreen;
import exiles.map.Minimap;
import exiles.pages.PageScreen;
import exiles.pins.MapSupport;
import exiles.social.SocialConfig;
import exiles.social.SocialScreen;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import static exiles.timers.Settings.Feature.*;

/** Every setting of the mod: a search at the top, sections at the left and one setting per row at the right. */
public final class UtilitySettingsScreen extends Screen {
    private enum Section {
        MAP("MAP", "Map & minimap", "Which map you use, and how it looks"),
        PINS(null, "Waypoints", "Saving places, and the way to them"),
        ITEMS("ITEMS", "Item list", "The searchable list beside your inventory"),
        AUCTION(null, "Auction house", "Prices, quick buy and sold items"),
        TOOLTIPS(null, "Item tooltips", "What the mod adds to an item's tooltip"),
        CRAFTS(null, "Pinned crafts", "Track what you are crafting"),
        TIMERS("TIMERS", "Mine timers", "Countdowns for the Elder Mines"),
        CUSTOM(null, "Custom timers", "Your own countdowns"),
        KEYS("GAME", "Keys", "Every key of the mod. Click one to change it."),
        CHAT(null, "Chat & players", "Chat tabs, filters, notes and coordinates"),
        GENERAL(null, "General", "Joining the server and your screen layout"),
        PAGES(null, "Website", "The website inside the game");
        /** The caption above it, or null when it belongs to the one before. */
        final String group, label, about;
        Section(String group, String label, String about) { this.group = group; this.label = label; this.about = about; }
    }
    @FunctionalInterface private interface Action { void run() throws IOException; }
    private record Part(AbstractWidget widget, int x, int y) {}
    /** One setting, a caption between them, or a few lines of text. */
    private static final class Row {
        final Section section;
        final String title, words;
        final List<String> lines;
        final List<Part> parts = new ArrayList<>();
        final boolean caption;
        /** It is listed somewhere else as well, so the search leaves this one out. */
        boolean again;
        boolean warns;
        int height, y;
        Row(Section section, String title, String words, List<String> lines, boolean caption) { this.section = section; this.title = title; this.words = words; this.lines = lines; this.caption = caption; }
    }

    private static final int TEXT = 0xFFE8F0F0, DIM = 0xFF9DB0B5, TITLE = 0xFF86DACE, EDGE = 0xFF66CABB, BACK = 0xF5131B21, SIDE = 0xFF0F161B, BOX = 0xFF1E2A31, LINE = 0xFF34454D, LIT = 0xFF2C4048, RED = 0xFFFF9990, GREEN = 0xFF90F1AF;
    private static final int HEAD = 28, FOOT = 24, CONTROL = 96;
    private static Section section = Section.MAP;
    private final List<Row> rows = new ArrayList<>();
    private final Map<GuiEventListener, Row> owners = new HashMap<>();
    private int x, y, w, h, side, cx, cw, top, bottom, content, scroll;
    private EditBox search;
    private String query = "", message = "";
    private boolean error, dragging;
    private String draftName = "", draftSpec = "";
    /** The key that is being changed, or null. */
    private KeyMapping waiting;
    private GuiEventListener seen;
    private Section making = Section.MAP;

    public UtilitySettingsScreen() { super(Component.literal("ExileUtilities")); }
    /** Opens on the item list section. */
    public static UtilitySettingsScreen items() { return at(Section.ITEMS); }
    /** Opens on the map section. */
    public static UtilitySettingsScreen map() { return at(Section.MAP); }
    private static UtilitySettingsScreen at(Section first) {
        section = first;
        return new UtilitySettingsScreen();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!CombatHud.on(minecraft)) onClose(); }

    // ---- The frame ----

    /** One can type what one is looking for at once. */
    @Override protected void setInitialFocus() { setFocused(search); }
    @Override protected void init() {
        boolean typing = search != null && getFocused() == search;
        w = Math.min(560, width - 12);
        h = Math.min(334, height - 8);
        x = (width - w) / 2;
        y = (height - h) / 2;
        side = w < 420 ? 92 : 116;
        cx = x + side + 12;
        cw = w - side - 24;
        top = y + HEAD + 28;
        bottom = y + h - FOOT;
        search = addRenderableWidget(new EditBox(font, cx, y + 6, cw - 20, 17, Component.literal("Search the settings")));
        search.setMaxLength(48);
        search.setHint(Component.literal("Search the settings"));
        search.setValue(query);
        search.setResponder(text -> {
            if (text.equals(query)) return;
            query = text;
            scroll = 0;
            say("");
            fill();
        });
        addRenderableWidget(new Flat(x + w - 24, y + 6, 17, 17, "x", false, this::onClose));
        int groups = (int) Stream.of(Section.values()).filter(s -> s.group != null).count(), room = h - HEAD - 10, caption = Math.min(15, Math.max(10, room / 20));
        int step = Math.clamp((room - groups * caption) / Section.values().length, 11, 18), by = y + HEAD + 4;
        for (var s : Section.values()) {
            if (s.group != null) by += caption;
            addRenderableWidget(new Tab(s, x, by, side, step));
            by += step;
        }
        addRenderableWidget(new Flat(x + w - 72, y + h - 20, 64, 16, "Done", false, this::onClose));
        fill();
        if (typing) setFocused(search);
    }
    private void say(String text) { message = text; error = false; }
    private void refresh(String text) { say(text); fill(); }
    private void report(String problem) { message = problem; error = !problem.isEmpty(); }
    private void run(Action action) {
        try { action.run(); }
        catch (IOException | IllegalArgumentException | IllegalStateException e) {
            error = true;
            message = e.getMessage() == null ? "Could not save this setting." : e.getMessage();
        }
    }

    /** Makes the rows of the open section, or those that the search finds. */
    private void fill() {
        // What has the focus is made again, so it is found by its place.
        int focused = -1, i = 0;
        for (var row : rows) for (var part : row.parts) { if (part.widget == getFocused()) focused = i; i++; }
        for (var widget : owners.keySet()) removeWidget(widget);
        owners.clear();
        rows.clear();
        if (query.isBlank()) make(section);
        else {
            var words = query.toLowerCase(Locale.ROOT).strip().split("\\s+");
            for (var s : Section.values()) {
                int from = rows.size();
                make(s);
                boolean whole = has(s.label, words);
                rows.subList(from, rows.size()).removeIf(r -> r.caption || r.again || r.title.isEmpty() || !whole && !has(s.label + " " + r.title + " " + String.join(" ", r.lines) + " " + r.words, words));
                if (rows.size() > from) rows.add(from, captioned(s.label));
            }
            if (rows.isEmpty()) { making = section; note("Nothing found. Try one word, such as “arrow”, “timer” or “key”."); }
        }
        content = 0;
        i = 0;
        for (var row : rows) {
            row.y = content;
            content += row.height;
            for (var part : row.parts) {
                owners.put(part.widget, row);
                addWidget(part.widget);
                if (i++ == focused && query.isBlank()) setFocused(seen = part.widget);
            }
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, content - (bottom - top)));
        place();
    }
    private static boolean has(String text, String[] words) {
        String low = text.toLowerCase(Locale.ROOT);
        for (var word : words) if (!low.contains(word)) return false;
        return true;
    }
    private void place() {
        for (var row : rows) for (var part : row.parts) { part.widget.setX(cx + part.x); part.widget.setY(top + row.y - scroll + part.y); }
    }
    private void make(Section s) {
        making = s;
        switch (s) {
            case MAP -> maps();
            case PINS -> pins();
            case ITEMS -> itemList();
            case AUCTION -> auction();
            case TOOLTIPS -> tooltips();
            case CRAFTS -> crafts();
            case TIMERS -> timers();
            case CUSTOM -> customTimers();
            case KEYS -> keys();
            case CHAT -> chat();
            case GENERAL -> general();
            case PAGES -> pages();
        }
    }

    // ---- Rows ----

    private List<String> split(String text, int room) {
        var lines = new ArrayList<String>();
        if (!text.isEmpty()) for (var line : font.getSplitter().splitLines(text, room, net.minecraft.network.chat.Style.EMPTY)) lines.add(line.getString(256));
        return lines;
    }
    private Row captioned(String text) {
        var row = new Row(making, text, "", List.of(), true);
        row.height = 20;
        return row;
    }
    private void caption(String text) { rows.add(captioned(text)); }
    private void note(String text) {
        var row = new Row(making, "", "", split(text, cw - 10), false);
        row.height = row.lines.size() * 10 + 8;
        rows.add(row);
    }
    /** A setting with its control at the right end. */
    private <T extends AbstractWidget> T row(String title, String about, String words, T control) {
        var row = new Row(making, title, words, split(about, cw - control.getWidth() - 20), false);
        row.height = Math.max(22, row.lines.size() * 10 + (row.lines.isEmpty() ? 20 : 19));
        row.parts.add(new Part(control, cw - 8 - control.getWidth(), (row.height - control.getHeight()) / 2));
        rows.add(row);
        return control;
    }
    private Row last() { return rows.getLast(); }
    private Switch toggle(String title, String about, String words, boolean on, Action action) { return row(title, about, words, new Switch(title, on, action)); }
    /** The value on a button. A click takes the next one. */
    private Flat choice(String title, String about, String words, String value, Action action) { return row(title, about, words, new Flat(0, 0, CONTROL, 16, value, true, action)); }
    private Flat action(String title, String about, String words, String label, Action action) { return row(title, about, words, new Flat(0, 0, 64, 16, label, false, action)); }
    private Switch feature(String title, String about, String words, Settings.Feature feature) { return feature(title, about, words, feature, ""); }
    private Switch feature(String title, String about, String words, Settings.Feature feature, String done) {
        return toggle(title, about, words, Settings.active.enabled(feature), () -> {
            Settings.active.toggle(feature).save();
            if (feature == PIN_IMPORT) MapSupport.reloadImport();
            refresh(done);
        });
    }
    @FunctionalInterface private interface Number { void set(int value) throws IOException; }
    /** A number that is saved as soon as it is right. Always stands for -1 where that is allowed. */
    private void number(String title, String about, String words, int value, int min, int max, boolean always, Number save) {
        var field = new EditBox(font, 0, 0, 56, 16, Component.literal(title));
        field.setMaxLength(8);
        field.setValue(value < 0 ? "always" : "" + value);
        String range = "From " + min + " to " + max + (always ? ", or always" : "");
        field.setTooltip(tip(range));
        field.setResponder(text -> {
            int next = always && text.strip().equalsIgnoreCase("always") ? -1 : text.strip().matches("\\d{1,7}") ? Integer.parseInt(text.strip()) : Integer.MIN_VALUE;
            boolean right = next == -1 || next >= min && next <= max;
            field.setTextColor(right ? 0xFFE0E0E0 : RED);
            if (!right) { message = range + "."; error = true; return; }
            run(() -> { save.set(next); say("Saved."); });
        });
        row(title, about, words, field);
    }
    private void adjust() {
        action("Place and size", "Move and resize the timers, pinned crafts and minimap", "drag position layout hud screen corner scale bigger smaller", "Adjust", () -> minecraft.gui.setScreen(new MoveHudScreen(this)));
        if (making != Section.GENERAL) last().again = true;
    }

    // ---- Sections ----

    private void maps() {
        boolean on = MapSupport.own(), others = MapSupport.others();
        String other = MapSupport.othersName();
        if (others) choice("Map to use", "The other map and minimap step aside", "xaero charted switch", on ? "ExileUtilities" : other, () -> { MapSupport.switchMap(); refresh(""); })
                .setTooltip(tip("ExileUtilities: this mod's map and minimap, and the other minimap is hidden. " + other + ": this mod's map steps aside, and pins and waypoints go there."));
        else feature("This mod's map", "A map of the whole world, and a minimap", "enable own", OWN_MAP);
        action("Full map", "Key: " + (on && MapSupport.worldMap() ? "M or " : "") + MapKeys.openName(), "open world large", "Open", MapSupport::openMap).active = on || others;
        caption("Minimap");
        toggle("Show the minimap", "", "hide", Minimap.chosen(), () -> { Minimap.toggle(); refresh(""); }).active = on;
        look(Minimap.Choice.SHAPE, "Shape", "", "round square circle", on);
        look(Minimap.Choice.VIEW, "View", "From straight above, or tilted", "3d 2d minimap tilt", on);
        look(Minimap.Choice.TURN, "Turn with me", Minimap.Choice.VIEW.on() ? "Needs the 2D view" : "The way you look is always up", "rotate spin north lock", on && !Minimap.Choice.VIEW.on());
        look(Minimap.Choice.COORDINATES, "Coordinates", "Your position below the minimap", "xyz", on);
        look(Minimap.Choice.PINS, "Places", "Mines, camps and your waypoints on it", "icons markers", on);
        look(Minimap.Choice.CAVES, "Cave view", "What is around you while you are under a roof", "underground", on);
        adjust();
        caption("Both maps");
        look(Minimap.Choice.YOU, "You are shown as", "", "marker player skin head arrow", on);
        caption("Full map in 3D");
        look(Minimap.Choice.LEAVES, "Trees up close", "See-through trees do not hide the ground", "leaves transparent", on);
        look(Minimap.Choice.QUALITY, "Quality while it moves", "Low is less work for the graphics card", "3d fps lag performance graphics", on)
                .setTooltip(tip("How the full map looks while it moves. When it stands still, both look the same."));
    }
    private AbstractWidget look(Minimap.Choice choice, String title, String about, String words, boolean active) {
        Action next = () -> { choice.toggle(); refresh(""); };
        AbstractWidget control = choice.value().equals("On") || choice.value().equals("Off") ? toggle(title, about, words, choice.on(), next) : choice(title, about, words, choice.value(), next);
        control.active = active;
        return control;
    }
    private void pins() {
        boolean charted = MapSupport.charted(), xaero = MapSupport.xaero();
        action("Your waypoints", "See, edit and delete them on the map", "list saved remove icon color", "Open", MapScreen::showWaypoints).active = MapSupport.own();
        key("quickpin", true);
        key("addwaypoint", true);
        caption("The way there");
        feature("Set waypoints", "The map, chat and item list can set a destination", "navigate guidance", NAVIGATE);
        feature("Direction arrow", "Points the way at the top of the screen", "guide hud compass", GUIDE_ARROW);
        feature("Beam", "A beam of light at your destination", "beacon", GUIDE_BEAM);
        feature("Path on the ground", "A walkable way, drawn on the ground", "line route trail", PATH_GROUND);
        feature("Path on maps", "The same way on the minimap and the full map", "line route trail", PATH_MAP)
                .setTooltip(tip("Dashes cross places you have not been to yet."));
        alarm();
        last().again = true;
        if (!charted && !xaero) { note("Which places the map shows is chosen on the map itself, under Map Layers."); return; }
        caption("Places in " + (xaero && !charted ? "Xaero's" : "your other map mod"));
        feature("Import pins", "Adds the official map's places to your other map mod", "xaero charted", PIN_IMPORT);
        if (charted) feature("Cross-lobby book", "One waypoint book for every lobby", "charted shared", SHARED_BOOK, "Waypoint storage changes after restarting Minecraft.");
        for (String name : MapSupport.categories()) {
            Boolean visible = MapSupport.categoryVisible(name);
            toggle(name, visible == null ? "Still loading" : "", "pins category", Boolean.TRUE.equals(visible), () -> { MapSupport.toggleCategory(name); refresh(""); }).active = visible != null;
        }
    }
    private void itemList() {
        var cfg = Settings.active;
        boolean list = cfg.enabled(ITEM_BROWSER), menus = cfg.enabled(BROWSER_IN_MENUS);
        choice("Show the item list", "Beside every menu, or only your own inventory", "hide browser jei", !list ? "Off" : menus ? "Everywhere" : "Inventory only", () -> {
            if (!list) Settings.active.toggle(ITEM_BROWSER).toggle(BROWSER_IN_MENUS).save();
            else Settings.active.toggle(menus ? BROWSER_IN_MENUS : ITEM_BROWSER).save();
            refresh("");
        });
        feature("Wiki key on items", "Opens the wiki page of the item under the mouse", "", ITEM_KEY);
        action("Item card", "Back to its usual place and size", "recipe card position reset", "Reset", () -> {
            Settings.active.withCard(Settings.Card.NORMAL).save();
            refresh("The item card is back to normal.");
        }).active = !cfg.card().equals(Settings.Card.NORMAL);
        key("itemfavorite", true);
        caption("How to use it");
        note("The tabs above the list show one kind of item. Items with a star are in the tab with the star. The list makes room for the minimap and your other panels, so you can put them anywhere.");
        note("Double-click the search below the list to highlight matching items in your inventory or a chest. Double-click again to stop.");
        note("Click an item for its recipe, uses and where to get it. Right-click to pin its craft. Drag the card by an empty part to move it, or by its corner to resize it.");
        note("Search by name, or @bow and @rare for the kind, #boomer for merchants, mobs and materials, @craftable for recipes.");
    }
    private void auction() {
        feature("Price lists", "The cheapest and newest listings beside the auction menu", "average refresh history", AUCTION_LISTS)
                .setTooltip(tip("Next to the auction menu: a refresh button, the cheapest and newest listings of an item, its average price and your history. Off: the key fills in the menu's own search."));
        feature("Quick buy button", "One click on a listing buys it", "", QUICK_BUY)
                .setTooltip(tip("It only asks for a second click when the item costs at least twice the usual price, or is badly worn."));
        feature("Price check on click", "A click on a listing compares its prices", "confirm purchase page lookup", LISTING_CHECK)
                .setTooltip(tip("The server's confirm page stays closed. Hold Shift while you click to open it. Off: a click always opens it."));
        feature("Sold notification", "A short note when one of your listings was sold", "sale toast alert", SALE_NOTICE)
                .setTooltip(tip("The server rarely says so itself, so the mod compares your listings each time you open the auction house."));
        feature("Auction key on items", "Searches auctions for the item under the mouse", "", AH_KEY);
    }
    private void tooltips() {
        for (var tip : TipVisibility.values())
            choice(tip.label(), switch (tip.modeLabel()) { case "shown" -> "Always there"; case "toggled" -> "Only while you hold " + TipVisibility.keyName(); default -> "Never there"; }, "lore drops",
                    switch (tip.modeLabel()) { case "shown" -> "Shown"; case "toggled" -> "Hold a key"; default -> "Hidden"; }, () -> { tip.cycle(); refresh(""); });
        key("sourcetips", true);
    }
    private void crafts() {
        feature("Show on screen", "The materials you still need", "hud pinned", CRAFT_HUD);
        choice("Style", "Icons take less room", "", Settings.active.enabled(CRAFT_NAMES) ? "Names" : "Icons only", () -> {
            Settings.active.toggle(CRAFT_NAMES).save();
            refresh("");
        }).setTooltip(tip("Long crafts always use icons on small screens."));
        adjust();
        caption("Pinned now");
        if (CraftPins.all().isEmpty()) { note("Nothing pinned. Right-click an item in the item list, or use /eu craft <item>."); return; }
        for (var pin : CraftPins.all()) action(pin.label(), "", "", "Unpin", () -> refresh(CraftPins.remove(pin.id())));
    }
    private void timers() {
        feature("Show timers on screen", "", "hud hide", HUD);
        number("Show before opening", "Minutes before a mine opens, or “always”", "warning how long", Settings.active.warning(), 0, 300, true, n -> Settings.active.withWarning(n).save());
        alarm();
        choice("Corner", "Or put them anywhere with Adjust", "position", Settings.active.position(), () -> {
            var corners = Settings.CORNERS;
            Settings.active.withCorner(corners.get((corners.indexOf(Settings.active.corner()) + 1) % corners.size())).save();
            refresh("");
        });
        adjust();
        caption("Mines");
        for (int i = 0; i < Schedule.MINES.size(); i++) feature(Schedule.MINES.get(i).name(), "", "elder mine timer", TimerList.SWITCHES.get(i));
    }
    /** From 0, which is off, to 60 minutes. */
    private void alarm() {
        row("Lead me to a mine", "Sets a waypoint before a mine opens", "elder alarm automatic timer", new Slider(MapBook.mineMinutes()))
                .setTooltip(tip("Before a mine that is switched on under Mine timers opens, it becomes your waypoint. If you already have a destination, chat asks first."));
    }
    private void customTimers() {
        caption("New timer");
        var form = new Row(making, "Add a custom timer", "name time schedule new", List.of(), false);
        int size = (cw - 74) / 2;
        var name = field(size, "Name", draftName, v -> draftName = v);
        var spec = field(size, "45m, 18:00 or 20m 5h 30m", draftSpec, v -> draftSpec = v);
        form.parts.add(new Part(name, 4, 15));
        form.parts.add(new Part(spec, size + 8, 15));
        form.parts.add(new Part(new Flat(0, 0, 50, 16, "Add", false, () -> {
            TimerList.custom.add(name.getValue().strip(), spec.getValue().strip(), Instant.now());
            draftName = draftSpec = "";
            refresh("Timer added.");
        }), cw - 58, 15));
        form.height = 36;
        rows.add(form);
        note("45m counts down once a day. 18:00 is UK time. 20m 5h 30m starts in 20 minutes, repeats every 5 hours and stays open for 30 minutes.");
        caption("Your timers");
        try {
            var names = TimerList.custom.all().stream().map(Schedule::name).toList();
            if (names.isEmpty()) note("No custom timers yet.");
            for (var timer : names) action(timer, "", "custom timer", "Remove", () -> { TimerList.custom.remove(timer); refresh("Removed " + timer + "."); });
        } catch (IOException e) { message = "Could not read saved timers."; error = true; }
    }
    private EditBox field(int size, String hint, String value, Consumer<String> changed) {
        var field = new EditBox(font, 0, 0, size, 16, Component.literal(hint));
        field.setMaxLength(128);
        field.setHint(Component.literal(hint));
        field.setValue(value);
        field.setResponder(changed);
        return field;
    }
    private void chat() {
        var cfg = SocialConfig.get();
        social("Chat tabs", "Separate tabs for guild, private and more", "", cfg.tabs, on -> cfg.tabs = on);
        social("Chat filters", "Hides messages that match your rules", "block mute spam", cfg.filters, on -> cfg.filters = on);
        social("Keyword alerts", "A sound or note for words you choose", "mention ping", cfg.alerts, on -> cfg.alerts = on);
        number("Messages kept", "How far back you can scroll", "chat history longer", cfg.history, 10, 50000, false, n -> { cfg.history = n; SocialScreen.apply(); });
        caption("Players and places");
        social("Player menu", "Click a name in chat for what you can do", "interaction", cfg.menu, on -> cfg.menu = on);
        social("Private notes", "Your own notes about players", "notebook", cfg.notes, on -> cfg.notes = on);
        social("Coordinates in chat", "Click them to set a waypoint", "clickable", cfg.coordinates, on -> cfg.coordinates = on);
        social("Distance in chat", "How far away those coordinates are", "", cfg.distance, on -> cfg.distance = on);
        caption("More");
        action("Rules, tabs and notebook", "Edit filters, alerts, tabs and notes", "hidden messages mentions colour sound", "Open", () -> minecraft.gui.setScreen(SocialScreen.home(this)));
    }
    private void social(String title, String about, String words, boolean on, Consumer<Boolean> set) { toggle(title, about, words, on, () -> { set.accept(!on); SocialScreen.apply(); refresh(""); }); }
    private void general() {
        feature("Join button", "On the title screen, straight to play.minebounds.com", "connect", JOIN_BUTTON);
        var again = Settings.active.reconnect();
        toggle("Auto reconnect", "Joins again after a restart or a lost connection", "rejoin", again.on(), () -> {
            Settings.active.withReconnect(new Settings.Reconnect(!again.on(), again.seconds())).save();
            refresh("");
        }).setTooltip(tip("Not after a ban, an AFK kick or a login from another place."));
        number("Seconds before trying again", "", "reconnect wait", again.seconds(), 5, 3600, false, n -> Settings.active.withReconnect(new Settings.Reconnect(Settings.active.reconnect().on(), n)).save());
        feature("Remember for new installs", "New instances start with your settings and waypoints", "backup copy modpack", KEEP_SETTINGS)
                .setTooltip(tip("Keeps a copy of your settings and waypoints on this computer. A new instance or modpack with this mod starts with them."));
        caption("Your screen");
        adjust();
        note("In your inventory you can also drag the timers, the pinned crafts, the minimap and the item card directly, and resize them by the square at their corner.");
    }
    private void pages() {
        feature("Website map key", "Opens the website's map with its key", "", MAP_KEY);
        feature("Wiki key", "Opens the wiki with its key", "", WIKI_KEY);
        feature("My location on the map", "Your position on the website's map", "", MAP_LOCATION);
        choice("Fullscreen", "Windowed helps if a page only appears when you tab out", "", Settings.active.enabled(KEEP_PAGE_FULLSCREEN) ? "Keep" : "Windowed", () -> {
            Settings.active.toggle(KEEP_PAGE_FULLSCREEN).save();
            refresh("");
        }).setTooltip(tip("Closing the page brings fullscreen back."));
        caption("Open a page");
        action("Website map", "", "", "Open", () -> PageScreen.open("worldmap"));
        action("Wiki", "", "", "Open", () -> PageScreen.open("wiki"));
        action("Event guide", "", "", "Open", () -> PageScreen.open("wiki/events"));
    }

    // ---- Keys ----

    private static final String KEY = "key.exileutilities.";
    /** They only work while a menu is open, so the same key can do something else in the world. */
    private static final List<String> IN_MENUS = List.of("itemrecipe", "itemfavorite", "itemwiki", "itemah", "sourcetips", "nextchat", "prevchat");
    private void keys() {
        caption("Map and waypoints");
        for (String name : List.of("fullmap", "quickpin", "addwaypoint", "zoomin", "zoomout")) key(name, false);
        caption("Items, while a menu is open");
        for (String name : List.of("itemrecipe", "itemfavorite", "itemwiki", "itemah", "sourcetips")) key(name, false);
        caption("Chat, while it is open");
        for (String name : List.of("nextchat", "prevchat")) key(name, false);
        caption("Windows");
        for (String name : List.of("settings", "map", "wiki")) key(name, false);
        caption("Everything else");
        action("All keys of the game", "Minecraft and your other mods", "controls key binds", "Open", () -> minecraft.gui.setScreen(new KeyBindsScreen(this, minecraft.options)));
    }
    private void key(String name, boolean again) {
        var key = KeyMapping.get(KEY + name);
        if (key == null) return;
        String title = switch (name) {
            case "fullmap" -> "Open the map"; case "quickpin" -> "Quick pin"; case "addwaypoint" -> "Add a waypoint here"; case "zoomin" -> "Minimap: zoom in"; case "zoomout" -> "Minimap: zoom out";
            case "itemrecipe" -> "Recipe of an item"; case "itemfavorite" -> "Add to favourites"; case "itemwiki" -> "Wiki page of an item"; case "itemah" -> "Auctions of an item"; case "sourcetips" -> "Tooltip sections";
            case "nextchat" -> "Next chat tab"; case "prevchat" -> "Previous chat tab"; case "settings" -> "These settings"; case "map" -> "Website map"; default -> "Wiki"; };
        String about = switch (name) {
            case "quickpin" -> "Saves where you stand at once. On the map: what is under the mouse"; case "addwaypoint" -> MapSupport.own() && MapSupport.others() && key.isUnbound() ? "Name, color and icon first. B works too" : "Name, color and icon first";
            case "fullmap" -> MapSupport.own() && MapSupport.worldMap() ? "M works too" : ""; case "sourcetips" -> "Hold it, for sections set to “Hold a key”"; default -> ""; };
        // Keys that only work together with F3 do not get in the way.
        var others = IN_MENUS.contains(name) || key.isUnbound() ? List.<String>of() : Stream.of(minecraft.options.keyMappings)
                .filter(k -> k != key && !k.getName().startsWith("key.debug.") && !(k.getName().startsWith(KEY) && IN_MENUS.contains(k.getName().substring(KEY.length()))) && k.saveString().equals(key.saveString()))
                .map(k -> Component.translatable(k.getName()).getString() + " (" + k.getCategory().label().getString() + ")").toList();
        boolean now = waiting == key;
        String value = now ? "Press a key…" : key.isUnbound() ? "Not set" : key.getTranslatedKeyMessage().getString();
        var button = choice(title, others.isEmpty() ? about : "Also used for: " + String.join(", ", others), "key bind hotkey shortcut keybind", value, () -> { waiting = waiting == key ? null : key; refresh(waiting == null ? "" : "Press a key or a mouse button. Esc leaves it empty."); });
        button.chosen = now;
        button.setTooltip(tip("Click, then press the new key. Esc leaves it empty."));
        last().warns = !others.isEmpty();
        last().again = again;
    }
    private void bind(InputConstants.Key next) {
        var key = waiting;
        waiting = null;
        key.setKey(next);
        KeyMapping.resetMapping();
        minecraft.options.save();
        refresh("Saved.");
    }

    // ---- Input ----

    private boolean inList(double my) { return my >= top && my < bottom; }
    /** What is scrolled out of sight cannot be clicked. */
    @Override public Optional<GuiEventListener> getChildAt(double mx, double my) {
        return super.getChildAt(mx, my).filter(child -> !owners.containsKey(child) || inList(my));
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (waiting != null) { bind(InputConstants.Type.MOUSE.getOrCreate(event.button())); return true; }
        if (content > bottom - top && event.isLeftMouse() && event.x() >= cx + cw && event.x() < cx + cw + 9 && inList(event.y())) { dragging = true; drag(event.y()); return true; }
        if (super.mouseClicked(event, doubleClick)) return true;
        // A switch can be clicked anywhere on its row.
        var row = at(event.x(), event.y());
        if (row != null && event.isLeftMouse() && !row.parts.isEmpty() && row.parts.getFirst().widget instanceof Switch s && s.active) {
            s.playDownSound(minecraft.getSoundManager());
            s.onPress(event);
            return true;
        }
        setFocused(null);
        return false;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) { drag(event.y()); return true; }
        return super.mouseDragged(event, dx, dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) { dragging = false; return true; }
        return super.mouseReleased(event);
    }
    private int bar() { return Math.max(16, (bottom - top) * (bottom - top) / content); }
    private void drag(double my) {
        int view = bottom - top, bar = bar();
        scroll = (int) Math.clamp(Math.round((my - top - bar / 2.0) / (view - bar) * (content - view)), 0, content - view);
    }
    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll = Math.clamp(scroll - Math.round(vertical * 30), 0, Math.max(0, content - (bottom - top)));
        return true;
    }
    @Override public boolean keyPressed(KeyEvent event) {
        if (waiting != null) { bind(event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event)); return true; }
        if (event.key() == InputConstants.KEY_ESCAPE && !query.isEmpty()) { search.setValue(""); setFocused(search); return true; }
        return super.keyPressed(event);
    }
    private Row at(double mx, double my) {
        if (!inList(my) || mx < cx - 4 || mx >= cx + cw) return null;
        for (var row : rows) if (my >= top + row.y - scroll && my < top + row.y - scroll + row.height) return row;
        return null;
    }

    // ---- Drawing ----

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        // With the keyboard, the list follows what has the focus.
        if (getFocused() != seen) {
            seen = getFocused();
            var row = owners.get(seen);
            if (row != null) scroll = Math.clamp(scroll, Math.max(0, row.y + row.height - (bottom - top)), row.y);
        }
        place();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF0D1418);
        g.fill(x, y, x + w, y + h, BACK);
        g.fill(x, y + 2, x + side, y + h, SIDE);
        g.fill(x, y, x + w, y + 2, EDGE);
        g.text(font, "ExileUtilities", x + 9, y + 11, 0xFFF4FAF8, true);
        boolean searching = !query.isBlank();
        g.text(font, searching ? "Results" : section.label, cx, y + HEAD + 3, TITLE, true);
        long found = rows.stream().filter(r -> !r.caption && !r.title.isEmpty()).count();
        g.text(font, font.plainSubstrByWidth(searching ? found == 1 ? "1 setting" : found + " settings" : section.about, cw), cx, y + HEAD + 14, DIM, false);
        g.fill(cx, top - 2, cx + cw, top - 1, LINE);
        g.enableScissor(cx - 4, top, cx + cw + 10, bottom);
        var over = at(g.mouseX(), g.mouseY());
        for (var row : rows) {
            int ry = top + row.y - scroll;
            if (ry + row.height <= top || ry >= bottom) continue;
            if (row.caption) { g.text(font, row.title, cx, ry + 8, TITLE, false); continue; }
            if (row.title.isEmpty()) { for (int i = 0; i < row.lines.size(); i++) g.text(font, row.lines.get(i), cx + 4, ry + 4 + i * 10, DIM, false); continue; }
            boolean off = !row.parts.isEmpty() && !row.parts.getFirst().widget.active;
            g.fill(cx, ry, cx + cw - 2, ry + row.height - 2, row == over ? 0xFF25343C : 0xFF19232A);
            int ty = row.lines.isEmpty() ? row.parts.size() > 1 ? ry + 4 : ry + (row.height - 2 - 8) / 2 : ry + 4;
            g.text(font, row.parts.size() > 1 ? row.title : font.plainSubstrByWidth(row.title, cw - 16 - row.parts.getFirst().widget.getWidth()), cx + 6, ty, off ? 0xFF6F8087 : TEXT, false);
            for (int i = 0; i < row.lines.size(); i++) g.text(font, row.lines.get(i), cx + 6, ry + 14 + i * 10, row.warns ? 0xFFFFC38A : off ? 0xFF56656B : DIM, false);
            for (var part : row.parts) part.widget.extractRenderState(g);
        }
        g.disableScissor();
        if (content > bottom - top) {
            int bar = bar(), at = top + (bottom - top - bar) * scroll / (content - (bottom - top));
            g.fill(cx + cw + 3, top, cx + cw + 6, bottom, BOX);
            g.fill(cx + cw + 3, at, cx + cw + 6, at + bar, dragging ? TITLE : EDGE);
        }
        g.fill(x + side, bottom, x + w, bottom + 1, LINE);
        if (!message.isEmpty()) g.text(font, font.plainSubstrByWidth(message, cw - 70), cx, y + h - 16, error ? RED : GREEN, false);
        super.extractRenderState(g);
        // The game leaves the hint out while one can type.
        if (query.isEmpty() && getFocused() == search) g.text(font, "Search the settings", search.getX() + 10, search.getY() + 5, 0xFF7F9399, false);
    }
    private static Tooltip tip(String text) { return Tooltip.create(Component.literal(text)); }

    // ---- Controls ----

    /** A flat button. One that shows a value has a small mark for the next one. */
    private final class Flat extends AbstractButton {
        private final boolean value;
        private final Action action;
        boolean chosen;
        Flat(int x, int y, int w, int h, String label, boolean value, Action action) { super(x, y, w, h, Component.literal(label)); this.value = value; this.action = action; }
        @Override public void onPress(InputWithModifiers input) { run(action); }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            boolean lit = active && (isHighlighted() || chosen);
            int l = getX(), t = getY(), r = getRight(), b = getBottom();
            g.fill(l, t, r, b, lit ? EDGE : LINE);
            g.fill(l + 1, t + 1, r - 1, b - 1, lit ? LIT : BOX);
            String text = font.plainSubstrByWidth(getMessage().getString(), width - 6);
            g.centeredText(font, text, (l + r) / 2, t + (height - 8) / 2, !active ? 0xFF6F8087 : chosen ? 0xFFFFDA87 : value ? TITLE : TEXT);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput to) { defaultButtonNarrationText(to); }
    }
    private final class Switch extends AbstractButton {
        private final boolean on;
        private final Action action;
        Switch(String label, boolean on, Action action) { super(0, 0, 26, 14, Component.literal(label + ": " + (on ? "On" : "Off"))); this.on = on; this.action = action; }
        @Override public void onPress(InputWithModifiers input) { run(action); }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int l = getX(), t = getY(), r = getRight(), b = getBottom();
            g.fill(l, t, r, b, active && isHighlighted() ? 0xFFE8F0F0 : on && active ? EDGE : LINE);
            g.fill(l + 1, t + 1, r - 1, b - 1, !active ? BOX : on ? 0xFF2F7D6F : 0xFF10171C);
            int knob = on ? r - 12 : l + 2;
            g.fill(knob, t + 2, knob + 10, b - 2, !active ? LINE : on ? 0xFFF4FAF8 : 0xFF7F9399);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput to) { defaultButtonNarrationText(to); }
    }
    private final class Tab extends AbstractButton {
        private final Section to;
        Tab(Section to, int x, int y, int w, int h) { super(x, y, w, h, Component.literal(to.label)); this.to = to; }
        @Override public void onPress(InputWithModifiers input) {
            section = to;
            scroll = 0;
            waiting = null;
            query = "";
            search.setValue("");
            refresh("");
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            boolean here = query.isBlank() && section == to;
            if (to.group != null) g.text(font, to.group, getX() + 9, getY() - 9, 0xFF5F737A, false);
            if (here || isHighlighted()) g.fill(getX(), getY(), getRight(), getBottom(), here ? LIT : BOX);
            if (here) g.fill(getX(), getY(), getX() + 2, getBottom(), EDGE);
            g.text(font, font.plainSubstrByWidth(to.label, width - 14), getX() + 9, getY() + (height - 8) / 2, here ? 0xFFF4FAF8 : 0xFFC3D0D5, false);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput to) { defaultButtonNarrationText(to); }
    }
    /** Minutes before a mine opens, from 0 to 60. */
    private final class Slider extends AbstractSliderButton {
        Slider(int minutes) { super(0, 0, CONTROL, 16, Component.empty(), minutes / 60.0); updateMessage(); }
        private int minutes() { return (int) Math.round(value * 60); }
        @Override protected void updateMessage() { setMessage(Component.literal(minutes() == 0 ? "Off" : minutes() + " min before")); }
        @Override protected void applyValue() {}
        @Override public void onRelease(MouseButtonEvent event) { super.onRelease(event); store(); }
        @Override public boolean keyPressed(KeyEvent event) { boolean used = super.keyPressed(event); if (used) store(); return used; }
        private void store() {
            if (minutes() == MapBook.mineMinutes()) return;
            report(MapBook.mineMinutes(minutes()));
        }
        @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
            int l = getX(), t = getY(), r = getRight(), b = getBottom(), knob = l + 1 + (int) Math.round(value * (width - 8));
            g.fill(l, t, r, b, isHighlighted() ? EDGE : LINE);
            g.fill(l + 1, t + 1, r - 1, b - 1, BOX);
            g.fill(l + 1, t + 1, knob, b - 1, 0xFF2F6D63);
            g.fill(knob, t + 1, knob + 6, b - 1, 0xFFE8F0F0);
            g.centeredText(font, getMessage(), (l + r) / 2, t + 4, TEXT);
        }
    }
}
