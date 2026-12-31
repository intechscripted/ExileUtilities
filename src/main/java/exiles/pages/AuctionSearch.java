package exiles.pages;

import exiles.combat.CombatHud;
import exiles.timers.mixin.AuctionDialogAccess;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.dialog.WaitingForResponseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

public final class AuctionSearch {
    private static final KeyEvent ENTER = new KeyEvent(257, 0, 0, false);
    private static final Set<String> FORM_TITLES = Set.of("search the auction house", "search auction house", "search auctions");
    private static String query;
    private static Object connection;
    private static Screen lastMenu;
    private static boolean openedFilter;
    private static long deadline;
    // Only active during a synchronous mod-initiated press on Minecraft's client thread.
    private static boolean automaticPress;
    private static boolean refusedAction;

    public static boolean permitDialogAction(Screen screen, Optional<ClickEvent> action) {
        if (!automaticPress) return action.isEmpty() || AuctionDesk.clicked(screen, action.get());
        ClickEvent e = action.orElse(null);
        if (e instanceof ClickEvent.Custom || e instanceof ClickEvent.ShowDialog) return true;
        if (e instanceof ClickEvent.RunCommand run && run.command().length() <= 180
                && run.command().matches("/?ah search(?: [^\\p{C}]{1,128})?")) return true;
        refusedAction = true;
        return false;
    }

    private static void press(Runnable activate, Consumer<String> notice) {
        automaticPress = true;
        refusedAction = false;
        try { activate.run(); }
        finally { automaticPress = false; }
        if (refusedAction) {
            clear();
            notice.accept("Use the auction menu to finish this search.");
        }
    }

    static String clean(String raw) {
        return raw.replaceAll("(?i)[\u00a7\ufffd][0-9a-fk-orx]", "").replaceAll("[\\p{C}]+", " ").strip().replaceAll("\\s+", " ");
    }

    static String label(String raw) {
        String s = Normalizer.normalize(clean(raw), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String small = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";
        for (int i = 0; i < small.length(); i++) s = s.replace(small.charAt(i), (char)('a' + i));
        return s.replaceAll("[^a-z0-9]+", " ").strip();
    }

    public static boolean open(Minecraft mc, String input) { return open(mc, input, net.minecraft.world.item.ItemStack.EMPTY); }
    static boolean open(Minecraft mc, String input, net.minecraft.world.item.ItemStack icon) {
        if (!CombatHud.on(mc)) {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("Join MineBounds Exiles to search its auction house."));
            return false;
        }
        String value = clean(input);
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1).strip();
        value = WikiItems.itemName(value);
        if (value.isBlank() || value.length() > 128) {
            mc.player.sendSystemMessage(Component.literal("Enter an auction item name (1-128 characters)."));
            return false;
        }
        String level = label(icon.getHoverName().getString());
        if (!icon.isEmpty() && level.matches(java.util.regex.Pattern.quote(label(value)) + " lv [0-9ivx]+")) value = clean(icon.getHoverName().getString());
        clear();
        if (!AuctionDesk.compare(mc, value, icon)) fill(mc, value);
        return true;
    }
    /** Opens the auction menu and types this name into its own search field. */
    static void fill(Minecraft mc, String value) {
        clear();
        query = value;
        connection = mc.getConnection();
        deadline = System.nanoTime() + 25_000_000_000L;
        if (!(mc.gui.screen() instanceof AuctionDialogAccess access && AuctionControls.auctionMenu(access.exilesDialog()))) {
            mc.getConnection().sendCommand("ah");
        }
    }

    private static void clear() {
        query = null;
        connection = null;
        lastMenu = null;
        openedFilter = false;
    }

    static void cancelOnEscape(Screen screen) {
        if (query != null && (screen == lastMenu || screen instanceof AuctionDialogAccess
                || screen instanceof WaitingForResponseScreen)) clear();
    }

    private static void collect(ContainerEventHandler parent, List<AbstractWidget> out) {
        for (var child : parent.children()) {
            if (child instanceof AbstractWidget widget && widget.isVisible() && widget.active) out.add(widget);
            if (child instanceof ContainerEventHandler nested) collect(nested, out);
        }
    }

    static List<ActionButton> actions(Dialog dialog) {
        if (dialog instanceof MultiActionDialog multi) return multi.actions();
        if (dialog instanceof SimpleDialog simple) return simple.mainActions();
        return List.of();
    }

    public static void tick(Minecraft mc) {
        AuctionDesk.tick(mc);
        if (query == null) return;
        if (connection != mc.getConnection() || !CombatHud.on(mc)) { clear(); return; }
        if (System.nanoTime() >= deadline) {
            mc.player.sendSystemMessage(Component.literal("Auction search timed out for " + query + "."));
            clear();
            return;
        }
        Screen screen = mc.gui.screen();
        if (lastMenu != null && screen == null && !openedFilter) { clear(); return; }
        if (screen == null || screen instanceof WaitingForResponseScreen || screen == lastMenu) return;
        if (screen instanceof AuctionDialogAccess access && screen instanceof DialogScreen<?> nativeScreen) {
            handleDialog(screen, access.exilesDialog(), event -> nativeScreen.runAction(Optional.of(event)),
                    message -> mc.player.sendSystemMessage(Component.literal(message)));
        } else if (screen instanceof AbstractContainerScreen<?> container && !openedFilter
                && (label(screen.getTitle().getString()).equals("auction house") || AuctionControls.auctionArtwork(screen.getTitle()))) {
            var menu = container.getMenu();
            if (menu != mc.player.containerMenu || !menu.getCarried().isEmpty() || mc.gameMode == null) return;
            var controls = menu.slots.stream().filter(Slot::isActive).filter(Slot::hasItem)
                    .filter(s -> s.container != mc.player.getInventory()
                            && label(s.getItem().getHoverName().getString()).equals("search or filter")).toList();
            if (controls.size() == 1) {
                lastMenu = screen;
                openedFilter = true;
                mc.gameMode.handleContainerInput(menu.containerId, controls.getFirst().index, 0, ContainerInput.PICKUP, mc.player);
            }
        }
    }

    static void handleDialog(Screen screen, Dialog dialog, Consumer<ClickEvent> activate, Consumer<String> notice) {
        if (query == null || screen == lastMenu) return;
        var widgets = new ArrayList<AbstractWidget>();
        collect(screen, widgets);
        if (FORM_TITLES.contains(label(dialog.common().title().getString()))) {
            var inputs = dialog.common().inputs().stream().filter(i -> i.control() instanceof TextInput).toList();
            var fields = widgets.stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
            if (inputs.size() != 1 || fields.size() != 1) return;
            var field = fields.getFirst();
            field.setValue(query);
            var submits = widgets.stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.active && label(b.getMessage().getString()).equals("search")).toList();
            boolean ready = field.getValue().equals(query) && submits.size() == 1;
            clear(); // onPress can synchronously replace the screen.
            if (ready) press(() -> submits.getFirst().onPress(ENTER), notice);
            else notice.accept("Check the auction search field, then press Search.");
            return;
        }
        if (!AuctionControls.auctionMenu(dialog)) {
            if (lastMenu != null) clear();
            return;
        }
        lastMenu = screen;
        if (openedFilter) return;
        var menuActions = actions(dialog);
        var buttons = widgets.stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> AuctionControls.namesSearch(b.getMessage().getString()) || menuActions.stream().anyMatch(a ->
                    a.button().label().equals(b.getMessage()) && a.button().tooltip().map(t -> AuctionControls.namesSearch(t.getString())).orElse(false)))
                .toList();
        if (buttons.size() == 1) {
            openedFilter = true;
            press(() -> buttons.getFirst().onPress(ENTER), notice);
            return;
        }
        // The menu can have a second, smaller button for the same thing.
        ClickEvent search = AuctionView.read(dialog).buttons().get(AuctionView.Button.SEARCH);
        if (search == null) search = AuctionControls.searchLink(dialog);
        if (search != null) {
            openedFilter = true;
            ClickEvent field = search;
            press(() -> activate.accept(field), notice);
        } else {
            notice.accept("Click Search or filter to look up " + query + ".");
        }
    }
}
