package exiles.timers;

import exiles.combat.CombatHud;
import exiles.combat.TipVisibility;
import exiles.items.CraftPins;
import exiles.map.MapBook;
import exiles.map.MapKeys;
import exiles.map.Minimap;
import exiles.pages.PageScreen;
import exiles.pins.MapSupport;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import static exiles.timers.Settings.Feature.*;

/** Every setting of the mod: sections at the left, one setting per row at the right. */
public final class UtilitySettingsScreen extends Screen {
    private enum Section {
        TIMERS("Mine timers", "Countdowns for the Elder Mines"),
        CUSTOM("Custom timers", "Your own countdowns"),
        ITEMS("Item list", "The searchable list beside your inventory"),
        TOOLTIPS("Item tooltips", "What the mod adds to an item's tooltip"),
        CRAFTS("Pinned crafts", "Track what you are crafting"),
        MAP("Map & minimap", "Which map you use, and how it looks"),
        PINS("Waypoints", "Guidance and pins"),
        PAGES("Website", "The website inside the game"),
        GENERAL("General", "Joining the server, keys and your screen layout");
        final String label, about;
        Section(String label, String about) { this.label = label; this.about = about; }
    }
    @FunctionalInterface private interface Action { void run() throws IOException; }
    private record Text(String text, int x, int y, int color) {}

    private static final int ROW = 22, SIDE_ROW = 21, HEIGHT = 236, TEXT = 0xFFE8F0F0, DIM = 0xFFB4C6C7;
    private static Section section = Section.TIMERS;
    private final List<Text> labels = new ArrayList<>();
    private int x, y, w, side, cx, cw, row;
    private String message = "";
    private boolean error;
    private String draftName = "", draftSpec = "";
    private int firstTimer;

    public UtilitySettingsScreen() { super(Component.literal("ExileUtilities")); }
    /** Opens on the item list section. */
    public static UtilitySettingsScreen items() {
        section = Section.ITEMS;
        return new UtilitySettingsScreen();
    }
    /** Opens on the map section. */
    public static UtilitySettingsScreen map() {
        section = Section.MAP;
        return new UtilitySettingsScreen();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!CombatHud.on(minecraft)) onClose(); }

    @Override protected void init() {
        labels.clear();
        w = Math.min(430, width - 12);
        x = (width - w) / 2;
        y = Math.max(2, (height - HEIGHT) / 2);
        side = w < 380 ? 82 : 104;
        cx = x + side + 10;
        cw = w - side - 10;
        int by = y + 20;
        for (var s : Section.values()) {
            button(x, by, side, s.label, null, () -> { section = s; refresh(""); }).active = s != section;
            by += SIDE_ROW;
        }
        by += 4;
        button(x, by, side, "Chat & players…", "Chat tabs, filters, friends and coordinates", () -> minecraft.gui.setScreen(exiles.social.SocialScreen.home(this)));
        row = y + 34;
        switch (section) {
            case TIMERS -> timers();
            case CUSTOM -> customTimers();
            case ITEMS -> items(Settings.active);
            case TOOLTIPS -> tooltips();
            case CRAFTS -> crafts();
            case MAP -> map(Settings.active);
            case PAGES -> pages();
            case PINS -> pins();
            case GENERAL -> general();
        }
        button(x + w - 70, y + HEIGHT - 23, 70, "Done", null, this::onClose);
    }

    private Button button(int bx, int by, int bw, String label, String tip, Action action) {
        var button = Button.builder(Component.literal(label), b -> {
            try { action.run(); }
            catch (IOException | IllegalArgumentException | IllegalStateException e) {
                error = true;
                message = e.getMessage() == null ? "Could not save this setting." : e.getMessage();
            }
        }).bounds(bx, by, bw, 20).build();
        if (tip != null) button.setTooltip(Tooltip.create(Component.literal(tip)));
        return addRenderableWidget(button);
    }
    private void refresh(String text) { message = text; error = false; rebuildWidgets(); }
    private void label(String text, int lx, int room) { labels.add(new Text(font.plainSubstrByWidth(text, room), lx, row + 6, TEXT)); }
    private void note(String text) {
        for (var line : font.getSplitter().splitLines(text, cw, net.minecraft.network.chat.Style.EMPTY)) {
            labels.add(new Text(line.getString(256), cx, row + 2, DIM));
            row += 10;
        }
        row += 4;
    }
    /** One row: the name at the left, the button that changes it at the right. */
    private Button setting(String name, String value, String tip, Action action) {
        int bw = Math.min(96, cw / 2);
        label(name, cx, cw - bw - 4);
        var button = button(cx + cw - bw, row, bw, value, tip, action);
        row += ROW;
        return button;
    }
    private static String onOff(boolean on) { return on ? "On" : "Off"; }
    private void feature(String name, String tip, Settings.Feature feature) { feature(name, tip, feature, ""); }
    private void feature(String name, String tip, Settings.Feature feature, String done) {
        setting(name, onOff(Settings.active.enabled(feature)), tip, () -> {
            Settings.active.toggle(feature).save();
            if (feature == PIN_IMPORT) MapSupport.reloadImport();
            refresh(done);
        });
    }
    /** Small switches side by side, for lists of the same kind. */
    private Button cell(int index, int columns, String name, boolean on, Action action) {
        int size = (cw - 4 * (columns - 1)) / columns;
        var button = button(cx + index % columns * (size + 4), row + index / columns * ROW, size, name + " · " + onOff(on), null, action);
        return button;
    }
    private EditBox field(int fx, int size, String hint, String value) {
        var field = addRenderableWidget(new EditBox(font, fx, row, size, 20, Component.literal(hint)));
        field.setMaxLength(128);
        field.setHint(Component.literal(hint));
        field.setValue(value);
        return field;
    }
    private static int number(String value, int min, int max, String end) {
        try { int n = Integer.parseInt(value.strip()); if (n >= min && n <= max) return n; } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a whole number from " + min + " to " + max + end);
    }

    private void timers() {
        feature("Show timers on screen", null, HUD);
        for (int i = 0; i < Schedule.MINES.size(); i++) {
            var mine = TimerList.SWITCHES.get(i);
            cell(i, 2, Schedule.MINES.get(i).name(), Settings.active.enabled(mine), () -> { Settings.active.toggle(mine).save(); refresh(""); });
        }
        row += 3 * ROW + 2;
        label("Show how long before opening", cx, cw - 100);
        var minutes = field(cx + cw - 96, 54, "always", Settings.active.warning() < 0 ? "always" : "" + Settings.active.warning());
        minutes.setTooltip(Tooltip.create(Component.literal("Minutes from 0 to 300, or always")));
        button(cx + cw - 40, row, 40, "Save", "Minutes from 0 to 300, or always", () -> {
            String s = minutes.getValue().strip();
            Settings.active.withWarning(s.equalsIgnoreCase("always") ? -1 : number(s, 0, 300, ", or always.")).save();
            refresh("Saved.");
        });
        row += ROW;
        setting("Corner", Settings.active.position(), "Click for the next corner. Use Adjust to place them anywhere.", () -> {
            var corners = Settings.CORNERS;
            Settings.active.withCorner(corners.get((corners.indexOf(Settings.active.corner()) + 1) % corners.size())).save();
            refresh("");
        });
        adjust();
        alarm();
    }
    private void adjust() { setting("Place and size", "Adjust…", "Move and resize the timers, the pinned crafts and the minimap", () -> minecraft.gui.setScreen(new MoveHudScreen(this))); }
    /** From 0, which is off, to 60 minutes. */
    private void alarm() {
        var slider = new AbstractSliderButton(cx, row, cw, 20, Component.empty(), MapBook.mineMinutes() / 60.0) {
            private int minutes() { return (int) Math.round(value * 60); }
            @Override protected void updateMessage() { setMessage(Component.literal("Set a waypoint: " + (minutes() == 0 ? "Off" : minutes() + " min before opening"))); }
            @Override protected void applyValue() {}
            @Override public void onRelease(MouseButtonEvent event) { super.onRelease(event); store(); }
            @Override public boolean keyPressed(KeyEvent event) { boolean used = super.keyPressed(event); if (used) store(); return used; }
            private void store() {
                if (minutes() == MapBook.mineMinutes()) return;
                report(MapBook.mineMinutes(minutes()));
            }
            { updateMessage(); }
        };
        slider.setTooltip(tip("Before a mine that is switched on here opens, it becomes your waypoint. If you already have a destination, chat asks first."));
        addRenderableWidget(slider);
        row += ROW;
    }
    private void report(String problem) { message = problem; error = !problem.isEmpty(); }
    private void map(Settings cfg) {
        boolean on = MapSupport.own(), others = MapSupport.others();
        String other = MapSupport.othersName();
        if (others) setting("Map to use", on ? "ExileUtilities" : other, "ExileUtilities: this mod's map and minimap, and the other minimap is hidden. " + other + ": this mod's map steps aside, and pins and waypoints go there.", () -> { MapSupport.switchMap(); refresh(""); });
        else setting("Map", onOff(on), "The mod's own map and minimap. Open it with " + MapKeys.openName() + ".", () -> toggle(OWN_MAP, ""));
        setting("Minimap", onOff(Minimap.chosen()), null, () -> { Minimap.toggle(); refresh(""); }).active = on;
        int i = 0;
        for (var choice : Minimap.Choice.values()) {
            var button = cell(i++, 2, choice.label, choice.on(), () -> { choice.toggle(); refresh(""); });
            button.setMessage(Component.literal(choice.label + " · " + choice.value()));
            button.active = on;
            if (choice == Minimap.Choice.QUALITY) button.setTooltip(tip("How the large map in 3D looks while it moves. High is the sharpest. Low is less work for the graphics card. When the map stands still, both look the same."));
        }
        // The last one is beside the choices, so that all rows fit.
        var open = cell(i++, 2, "Open the full map", false, MapSupport::openMap);
        open.setMessage(Component.literal("Open the full map"));
        open.setTooltip(tip("Key: " + (on && MapSupport.worldMap() ? "M or " : "") + MapKeys.openName()));
        open.active = on || others;
        row += Math.ceilDiv(i, 2) * ROW;
        adjust();
        row += 2;
        // One short line, because the last button is beside it.
        note(on || !others ? "The whole world comes with the mod." : "Choose ExileUtilities for this mod's map.");
    }
    private void customTimers() {
        note("Time: 45m, 18:00 (UK time), or a schedule like 20m 5h 30m: starts in, repeats every, stays open.");
        int size = (cw - 54) / 2;
        var name = field(cx, size, "Timer name", draftName);
        var spec = field(cx + size + 4, size, "Time or schedule", draftSpec);
        name.setResponder(v -> draftName = v);
        spec.setResponder(v -> draftSpec = v);
        button(cx + cw - 46, row, 46, "Add", null, () -> {
            TimerList.custom.add(name.getValue().strip(), spec.getValue().strip(), Instant.now());
            draftName = draftSpec = "";
            refresh("Timer added.");
        });
        row += ROW + 6;
        try {
            var names = TimerList.custom.all().stream().map(Schedule::name).toList();
            if (names.isEmpty()) { note("No custom timers yet."); return; }
            int shown = 5;
            if (firstTimer >= names.size()) firstTimer = 0;
            for (var timer : names.subList(firstTimer, Math.min(names.size(), firstTimer + shown)))
                setting(timer, "Remove", null, () -> { TimerList.custom.remove(timer); refresh("Removed " + timer + "."); });
            if (names.size() > shown) setting(names.size() + " timers", "Show more", null, () -> { firstTimer += shown; refresh(""); });
        } catch (IOException e) { message = "Could not read saved timers."; error = true; }
    }
    private void items(Settings cfg) {
        boolean list = cfg.enabled(ITEM_BROWSER), menus = cfg.enabled(BROWSER_IN_MENUS);
        setting("Show the item list", !list ? "Off" : menus ? "Everywhere" : "Inventory only", "Everywhere, only beside your own inventory, or off", () -> {
            if (!list) Settings.active.toggle(ITEM_BROWSER).toggle(BROWSER_IN_MENUS).save();
            else Settings.active.toggle(menus ? BROWSER_IN_MENUS : ITEM_BROWSER).save();
            refresh("");
        });
        feature("Wiki key on items", "Opens the wiki page of the item under the mouse", ITEM_KEY);
        feature("Auction key on items", "Searches auctions for the item under the mouse", AH_KEY);
        feature("Auction price lists", "Next to the auction menu: a refresh button, the cheapest and newest listings of an item, and its average price. Off: the key fills in the menu's own search.", AUCTION_LISTS);
        feature("Quick buy button", "A Buy button on each auction listing. One click buys it. Only when it costs at least twice the usual price of your last search does it ask for a second click.", QUICK_BUY);
        feature("Sold notification", "A short note at the top right when one of your listings was sold. The server rarely says so itself, so the mod compares your listings each time you open the auction house.", SALE_NOTICE);
        setting("Item card place and size", "Reset", "In your inventory, drag the card by any empty part. Drag the square at its corner to resize it.", () -> {
            Settings.active.withCard(Settings.Card.NORMAL).save();
            refresh("The item card is back to normal.");
        }).active = !cfg.card().equals(Settings.Card.NORMAL);
        row += 2;
        note("Click an item for its recipe, uses and where to get it. Right-click to pin its craft. Drag the card by an empty part to move it, or by its corner to resize it.");
        note("Search by name, or @bow and @rare for the kind, #boomer for merchants, mobs and materials, @craftable for recipes.");
    }
    private void tooltips() {
        for (var tip : TipVisibility.values())
            setting(tip.label(), switch (tip.modeLabel()) { case "shown" -> "Shown"; case "toggled" -> "Toggled"; default -> "Hidden"; },
                    "Shown: always. Toggled: while you hold " + TipVisibility.keyName() + ". Hidden: never.", () -> { tip.cycle(); refresh(""); });
        row += 2;
        note("Shown: always there.");
        note("Toggled: only while you hold " + TipVisibility.keyName() + ".");
        note("Hidden: never there.");
    }
    private void crafts() {
        feature("Show on screen", null, CRAFT_HUD);
        setting("Style", Settings.active.enabled(CRAFT_NAMES) ? "Names" : "Icons only", "Icons only takes less room. Long crafts always use it on small screens.", () -> {
            Settings.active.toggle(CRAFT_NAMES).save();
            refresh("");
        });
        adjust();
        if (CraftPins.all().isEmpty()) { row += 2; note("Nothing pinned. Right-click an item in the item list, or use /eu craft <item>."); return; }
        for (var pin : CraftPins.all()) setting(pin.label(), "Unpin", null, () -> refresh(CraftPins.remove(pin.id())));
    }
    private void pages() {
        feature("Website map key", "Opens the website's map with its key", MAP_KEY);
        feature("Wiki key", "Opens the wiki with its key", WIKI_KEY);
        feature("My location on the map", null, MAP_LOCATION);
        setting("Fullscreen", Settings.active.enabled(KEEP_PAGE_FULLSCREEN) ? "Keep" : "Windowed",
                "Choose Windowed if the map or wiki only appears when you tab out. Closing the page restores fullscreen.", () -> {
            Settings.active.toggle(KEEP_PAGE_FULLSCREEN).save();
            refresh("");
        });
        setting("Website map", "Open", null, () -> PageScreen.open("worldmap"));
        setting("Wiki", "Open", null, () -> PageScreen.open("wiki"));
        setting("Event guide", "Open", null, () -> PageScreen.open("wiki/events"));
    }
    private void general() {
        feature("Join button on title screen", "A button that joins play.minebounds.com", JOIN_BUTTON);
        var again = Settings.active.reconnect();
        setting("Auto reconnect", onOff(again.on()), "Joins again by itself after the server closes, restarts or the connection is lost. Not after a ban, an AFK kick or a login from another place.", () -> {
            Settings.active.withReconnect(new Settings.Reconnect(!again.on(), again.seconds())).save();
            refresh("");
        });
        label("Seconds before trying again", cx, cw - 100);
        var seconds = field(cx + cw - 96, 54, "30", "" + again.seconds());
        seconds.setTooltip(tip("From 5 to 3600 seconds"));
        button(cx + cw - 40, row, 40, "Save", "From 5 to 3600 seconds", () -> {
            Settings.active.withReconnect(new Settings.Reconnect(again.on(), number(seconds.getValue(), 5, 3600, "."))).save();
            refresh("Saved.");
        });
        row += ROW;
        feature("Remember for new installs", "Keeps a copy of your settings and waypoints on this computer. A new instance or modpack with this mod starts with them.", KEEP_SETTINGS);
        adjust();
        setting("Keys", "Change…", "All keys of the mod are under ExileUtilities", () -> minecraft.gui.setScreen(new KeyBindsScreen(this, minecraft.options)));
        row += 2;
        note("In your inventory you can also drag the timers, the pinned crafts, the minimap and the item card directly, and resize them by the square at their corner.");
    }
    private void pins() {
        boolean charted = MapSupport.charted(), xaero = MapSupport.xaero();
        cell(0, 2, "Set waypoints", Settings.active.enabled(NAVIGATE), () -> toggle(NAVIGATE, "")).setTooltip(tip("Lets the map, chat and item list set a destination"));
        cell(1, 2, "Beam", Settings.active.enabled(GUIDE_BEAM), () -> toggle(GUIDE_BEAM, "")).setTooltip(tip("A beam of light at your destination. Charted draws its own."));
        cell(2, 2, "Direction arrow", Settings.active.enabled(GUIDE_ARROW), () -> toggle(GUIDE_ARROW, ""));
        cell(3, 2, "Path on ground", Settings.active.enabled(PATH_GROUND), () -> toggle(PATH_GROUND, "")).setTooltip(tip("Draws a walkable way to your destination on the ground"));
        cell(4, 2, "Path on maps", Settings.active.enabled(PATH_MAP), () -> toggle(PATH_MAP, "")).setTooltip(tip("Shows the way on the minimap and world map. Dashes cross places you have not been to yet."));
        int used = 5;
        if (charted || xaero) cell(used++, 2, "Import pins", Settings.active.enabled(PIN_IMPORT), () -> { toggle(PIN_IMPORT, ""); MapSupport.reloadImport(); }).setTooltip(tip("Adds the official map's places to your other map mod"));
        if (charted) cell(used++, 2, "Cross-lobby book", Settings.active.enabled(SHARED_BOOK), () -> toggle(SHARED_BOOK, "Waypoint storage changes after restarting Minecraft."));
        row += (used + 1) / 2 * ROW + 2;
        if (!charted && !xaero) { note("Which places the mod's own map shows is chosen on the map itself, under Map Layers."); return; }
        labels.add(new Text(xaero && !charted ? "Places in Xaero's" : "Places in your other map mod", cx, row, DIM));
        row += 11;
        var names = MapSupport.categories();
        // Long names need the room of a wide column.
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            Boolean visible = MapSupport.categoryVisible(name);
            var b = cell(i, 2, name, Boolean.TRUE.equals(visible), () -> { MapSupport.toggleCategory(name); refresh(""); });
            if (visible == null) { b.active = false; b.setMessage(Component.literal(name + " · …")); }
        }
    }
    private void toggle(Settings.Feature feature, String done) throws IOException { Settings.active.toggle(feature).save(); refresh(done); }
    private static Tooltip tip(String text) { return Tooltip.create(Component.literal(text)); }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(x - 6, y - 2, x + w + 6, y + HEIGHT + 1, 0xF219242A);
        g.fill(x - 6, y - 2, x + w + 6, y, 0xFF66CABB);
        g.fill(x + side + 4, y + 6, x + side + 5, y + HEIGHT - 5, 0xFF34454D);
        g.text(font, "ExileUtilities", x, y + 7, 0xFFF4FAF8, true);
        g.text(font, section.label, cx, y + 7, 0xFF86DACE, true);
        g.text(font, font.plainSubstrByWidth(section.about, cw), cx, y + 19, DIM, false);
        for (var t : labels) g.text(font, t.text(), t.x(), t.y(), t.color(), false);
        if (!message.isEmpty()) g.text(font, font.plainSubstrByWidth(message, cw - 76), cx, y + HEIGHT - 16, error ? 0xFFFF9990 : 0xFFA1DFC6, false);
        super.extractRenderState(g);
    }
}
