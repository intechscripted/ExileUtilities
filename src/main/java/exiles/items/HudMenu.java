package exiles.items;

import exiles.combat.CombatHud;
import exiles.map.Minimap;
import exiles.pages.ItemWiki;
import exiles.timers.PanelGrab;
import exiles.timers.PanelSize;
import exiles.timers.TimerHud;
import exiles.timers.TimerPlace;
import exiles.timers.mixin.HoveredSlotAccess;
import java.io.IOException;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** Lets the player move and resize the timers, the pinned crafts and the minimap while the inventory or a container is open. */
public final class HudMenu {
    /** A panel of the HUD that can be changed here. */
    public abstract static class Piece {
        /** Set by the HUD each frame that it has something to show, and read once by the open menu. */
        private boolean offered, shown, front;

        protected abstract TimerHud.Panel panel(Minecraft mc, int width, int height);
        protected abstract void draw(GuiGraphicsExtractor g, Minecraft mc, TimerHud.Panel at);
        /** What a click at this spot does instead of moving the panel, or null. */
        protected Runnable button(TimerHud.Panel at, double x, double y) { return null; }
        protected String buttonTip() { return ""; }
        protected abstract TimerPlace place();
        protected abstract int size();
        protected abstract String corner();
        protected abstract void adjust(TimerPlace place, int size);
        protected abstract void store() throws IOException;

        /** The HUD calls this before drawing. True when the open menu draws the panel, in front of itself. */
        public final boolean offer(Minecraft mc) {
            offered = true;
            return front = inFront(mc.gui.screen(), mc, this);
        }
    }
    static final Piece CRAFTS = new Piece() {
        protected TimerHud.Panel panel(Minecraft mc, int width, int height) { return CraftHud.panel(mc.font, place(), size(), width, height); }
        protected void draw(GuiGraphicsExtractor g, Minecraft mc, TimerHud.Panel at) { CraftHud.draw(g, mc.font, at, true, grab == null ? CraftHud.closing(at, g.mouseX(), g.mouseY()) : null); }
        protected Runnable button(TimerHud.Panel at, double x, double y) {
            String id = CraftHud.closing(at, x, y);
            return id == null ? null : () -> ItemBrowser.say(CraftPins.remove(id));
        }
        protected String buttonTip() { return "Unpin this craft"; }
        protected TimerPlace place() { return CraftPins.place(); }
        protected int size() { return CraftPins.size(); }
        protected String corner() { return CraftHud.corner(place()); }
        protected void adjust(TimerPlace place, int size) { CraftPins.adjust(place, size); }
        protected void store() throws IOException { CraftPins.store(); }
    };
    /** The one on top first. */
    private static final List<Piece> PIECES = List.of(CRAFTS, TimerHud.PIECE, Minimap.PIECE);
    private static PanelGrab grab;
    private static Piece held;
    /** True from a click on a button until the mouse is released. */
    private static boolean pressed;

    private HudMenu() {}

    /** Register before the item list, whose panel is drawn on top. */
    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, opened, width, height) -> {
            if (!usable(opened) || !CombatHud.on(mc)) return;
            grab = null;
            pressed = false;
            for (var piece : PIECES) piece.offered = piece.shown = false;
            ScreenEvents.remove(opened).register(s -> { grab = null; store(); });
            ScreenEvents.afterForeground(opened).register((s, g) -> draw(s, mc, g));
            ScreenMouseEvents.allowMouseClick(opened).register((s, event) -> {
                grab = null;
                pressed = false;
                if (!event.isLeftMouse() || !reachable(s, event.x(), event.y())) return true;
                held = under(s, mc, event.x(), event.y());
                if (held == null) return true;
                var at = held.panel(mc, s.width, s.height);
                var button = held.front ? held.button(at, event.x(), event.y()) : null;
                if (button != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
                    button.run();
                    pressed = true;
                    ItemBrowser.unfocus();
                    return false;
                }
                grab = PanelGrab.handle(at, held.corner(), event.x(), event.y());
                if (grab == null) grab = PanelGrab.body(at, event.x(), event.y());
                if (grab == null) return true;
                ItemBrowser.unfocus();
                return false;
            });
            ScreenMouseEvents.allowMouseDrag(opened).register((s, event, dx, dy) -> {
                if (grab == null) return true;
                if (grab.resizing()) held.adjust(held.place(), grab.size(event.x(), event.y()));
                else held.adjust(grab.place(held.panel(mc, s.width, s.height), event.x(), event.y(), s.width, s.height), held.size());
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(opened).register((s, event) -> {
                if (pressed) { pressed = false; return false; }
                if (grab == null) return true;
                grab = null;
                store();
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(opened).register((s, x, y, h, v) -> {
                if (v == 0 || grab != null || !reachable(s, x, y)) return true;
                for (var piece : PIECES) {
                    if (!piece.shown) continue;
                    var at = piece.panel(mc, s.width, s.height);
                    if (!at.contains(x, y)) continue;
                    piece.adjust(piece.place(), PanelSize.of(at.size() + (v > 0 ? PanelSize.STEP : -PanelSize.STEP)));
                    return false;
                }
                return true;
            });
        });
    }
    /** Where the panels are right now, so that the item list can go around them. */
    static List<TimerHud.Panel> shown(Screen s, Minecraft mc) { return PIECES.stream().filter(piece -> piece.shown).map(piece -> piece.panel(mc, s.width, s.height)).toList(); }
    private static boolean usable(Screen screen) { return screen instanceof AbstractContainerScreen<?> && !(screen instanceof CreativeModeInventoryScreen); }
    private static void store() {
        for (var piece : PIECES)
            try { piece.store(); }
            catch (IOException e) { System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not save where the panels are", e); }
    }

    /** The slots, and the recipe book when it is open. */
    private static TimerHud.Panel menu(Screen s) {
        var at = (HoveredSlotAccess) s;
        int book = at.exilesLeft() == (s.width - at.exilesWidth()) / 2 ? 0 : 150;
        return new TimerHud.Panel(at.exilesLeft() - book, at.exilesTop(), at.exilesWidth() + book, at.exilesHeight(), PanelSize.NORMAL);
    }
    /** The menu, the item list and the wiki always get their own clicks. */
    private static boolean reachable(Screen s, double x, double y) { return !ItemWiki.covers(s) && !menu(s).contains(x, y) && !ItemBrowser.blocks(s, x, y); }
    /** Squares first, so one is never blocked by the other panel. */
    private static Piece under(Screen s, Minecraft mc, double x, double y) {
        for (var piece : PIECES) if (piece.shown && PanelGrab.onHandle(piece.panel(mc, s.width, s.height), piece.corner(), x, y)) return piece;
        for (var piece : PIECES) if (piece.shown && piece.panel(mc, s.width, s.height).contains(x, y)) return piece;
        return null;
    }
    /** True when the panel is drawn over the open menu instead of behind it. It stays behind where it would hide slots. */
    private static boolean inFront(Screen s, Minecraft mc, Piece piece) {
        if (!usable(s)) return false;
        if (grab != null && held == piece) return true;
        var at = piece.panel(mc, s.width, s.height);
        var menu = menu(s);
        return at.left() >= menu.left() + menu.width() || at.left() + at.width() <= menu.left()
                || at.top() >= menu.top() + menu.height() || at.top() + at.height() <= menu.top();
    }

    private static void draw(Screen s, Minecraft mc, GuiGraphicsExtractor g) {
        for (var piece : PIECES) { piece.shown = piece.offered; piece.offered = false; }
        int mx = g.mouseX(), my = g.mouseY();
        var active = grab != null ? held : reachable(s, mx, my) ? under(s, mc, mx, my) : null;
        for (var piece : PIECES.reversed()) {
            if (!piece.shown || !piece.front && piece != active) continue;
            var at = piece.panel(mc, s.width, s.height);
            boolean handle = piece == active && (grab == null ? PanelGrab.onHandle(at, piece.corner(), mx, my) : grab.resizing());
            g.nextStratum();
            if (piece.front) {
                if (piece == active) PanelGrab.frame(g, at, grab != null ? PanelGrab.BUSY : PanelGrab.CHOSEN);
                piece.draw(g, mc, at);
            }
            if (piece != active) continue;
            PanelGrab.drawHandle(g, at, piece.corner(), handle ? PanelGrab.READY : PanelGrab.CHOSEN);
            if (grab != null && grab.resizing()) PanelGrab.drawSize(g, mc.font, at, s.width, s.height);
            else if (grab == null && piece.front && piece.button(at, mx, my) != null) g.setComponentTooltipForNextFrame(mc.font, List.of(Component.literal(piece.buttonTip())), mx, my);
            else if (grab == null && handle) g.setComponentTooltipForNextFrame(mc.font, List.of(Component.literal("Drag or scroll to resize")), mx, my);
        }
    }
}
