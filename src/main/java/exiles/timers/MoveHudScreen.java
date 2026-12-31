package exiles.timers;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.combat.CombatHud;
import exiles.items.CraftHud;
import exiles.items.CraftPins;
import exiles.map.Minimap;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the timers, the pinned crafts and the minimap to any place on the screen, and make each one larger or smaller. */
public final class MoveHudScreen extends Screen {
    private static final int KEYPAD_MINUS = 86;

    /** One panel with the place and the size that it gets when this screen closes. */
    private abstract static class Part {
        final String name;
        TimerPlace place;
        int size;
        Part(String name, TimerPlace place, int size) { this.name = name; this.place = place; this.size = size; }
        abstract TimerHud.Panel panel();
        abstract String corner();
        abstract void draw(GuiGraphicsExtractor g, TimerHud.Panel at);
        abstract void store() throws IOException;
        void reset() { place = null; size = PanelSize.NORMAL; }
    }

    private final Screen parent;
    /** The one on top first. */
    private final List<Part> parts = new ArrayList<>();
    /** The panel that was used last. The keys and the size buttons change it. */
    private Part chosen;
    private PanelGrab grab;
    private String error = "";

    public MoveHudScreen(Screen parent) {
        super(Component.literal("Move and resize panels"));
        this.parent = parent;
        parts.add(new Part("Pinned crafts", CraftPins.place(), CraftPins.size()) {
            TimerHud.Panel panel() { return CraftHud.panel(font, place, size, width, height); }
            String corner() { return CraftHud.corner(place); }
            void draw(GuiGraphicsExtractor g, TimerHud.Panel at) { CraftHud.draw(g, font, at); }
            void store() throws IOException { CraftPins.adjust(place, size); CraftPins.store(); }
        });
        parts.add(new Part("Timers", Settings.active.place(), Settings.active.size()) {
            private String corner = Settings.active.corner();
            private Settings draft() { return (place == null ? Settings.active.withCorner(corner) : Settings.active.withPlace(place)).withSize(size); }
            TimerHud.Panel panel() { return TimerHud.panel(font, rows(), draft(), width, height); }
            String corner() { return draft().corner(); }
            void draw(GuiGraphicsExtractor g, TimerHud.Panel at) { TimerHud.draw(g, font, rows(), at, corner().endsWith("right")); }
            void store() throws IOException { if (!draft().equals(Settings.active)) draft().save(); }
            @Override void reset() { super.reset(); corner = "top-left"; }
        });
        if (Minimap.on()) parts.add(new Part("Minimap", Minimap.place(), Minimap.size()) {
            TimerHud.Panel panel() { return Minimap.panel(place, size, width, height); }
            String corner() { return Minimap.corner(place); }
            void draw(GuiGraphicsExtractor g, TimerHud.Panel at) { Minimap.draw(g, minecraft, at); }
            void store() { Minimap.adjust(place, size); Minimap.store(); }
        });
        chosen = parts.get(1);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!CombatHud.on(minecraft)) minecraft.gui.setScreen(null); }
    /** The game stays clear behind the panels. */
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    @Override protected void init() {
        int x = width / 2 - 102, y = height / 2;
        button("-", x, y - 14, 20, () -> resize(-PanelSize.STEP));
        button("+", x + 184, y - 14, 20, () -> resize(PanelSize.STEP));
        button("Reset all", x, y + 16, 100, () -> {
            parts.forEach(Part::reset);
            error = "";
        });
        button("Done", x + 104, y + 16, 100, this::onClose);
    }
    private void button(String label, int x, int y, int width, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, width, 20).build());
    }

    /** Every timer that is switched on, also those too far from opening to show in game. */
    private static List<Schedule.Entry> rows() {
        var rows = TimerList.hudEntries(System.currentTimeMillis() / 1000, Settings.active.withWarning(-1));
        return rows.isEmpty() ? List.of(new Schedule.Entry("Example timer opens in 1:00:00", false, 3600)) : rows;
    }
    private void place(TimerPlace place) {
        chosen.place = place;
        error = "";
    }
    private void size(int value) {
        chosen.size = value;
        error = "";
    }
    private void resize(int by) { size(PanelSize.of(chosen.panel().size() + by)); }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (!event.isLeftMouse()) return false;
        // Squares first, so one is never blocked by the other panel.
        for (boolean square : new boolean[]{true, false}) for (var part : parts) {
            var at = part.panel();
            grab = square ? PanelGrab.handle(at, part.corner(), event.x(), event.y()) : PanelGrab.body(at, event.x(), event.y());
            if (grab == null) continue;
            chosen = part;
            return true;
        }
        return false;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (grab == null) return super.mouseDragged(event, dx, dy);
        if (grab.resizing()) size(grab.size(event.x(), event.y()));
        else place(grab.place(chosen.panel(), event.x(), event.y(), width, height));
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        grab = null;
        return super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0 && grab == null) for (var part : parts) {
            if (!part.panel().contains(x, y)) continue;
            chosen = part;
            resize(vertical > 0 ? PanelSize.STEP : -PanelSize.STEP);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_EQUALS || key == InputConstants.KEY_ADD) { resize(PanelSize.STEP); return true; }
        if (key == InputConstants.KEY_MINUS || key == KEYPAD_MINUS) { resize(-PanelSize.STEP); return true; }
        int step = event.hasShiftDown() ? 10 : 1;
        int dx = event.isRight() ? step : event.isLeft() ? -step : 0, dy = event.isDown() ? step : event.isUp() ? -step : 0;
        if (dx == 0 && dy == 0) return super.keyPressed(event);
        var at = chosen.panel();
        place(TimerPlace.of(TimerPlace.fit(at.left() + dx, at.width(), width), TimerPlace.fit(at.top() + dy, at.height(), height), at.width(), at.height(), width, height));
        return true;
    }
    @Override public void onClose() {
        try {
            if (error.isEmpty()) for (var part : parts) part.store();
            minecraft.gui.setScreen(parent);
        } catch (IOException e) { error = "Could not save this. Press Done again to leave without saving."; }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x50000000);
        for (var part : parts.reversed()) {
            var at = part.panel();
            PanelGrab.frame(g, at, color(part));
            part.draw(g, at);
            boolean ready = grab == null ? PanelGrab.onHandle(at, part.corner(), g.mouseX(), g.mouseY()) : part == chosen && grab.resizing();
            PanelGrab.drawHandle(g, at, part.corner(), ready ? PanelGrab.READY : color(part));
            g.nextStratum();
        }
        var now = chosen.panel();
        // The box in the middle would hide a panel that is dragged there.
        if (grab != null) {
            if (grab.resizing()) PanelGrab.drawSize(g, font, now, width, height);
            return;
        }
        g.fill(width / 2 - 124, height / 2 - 52, width / 2 + 124, height / 2 + 44, 0xE010181D);
        centered(g, "Drag to move · Drag the square to resize", -44, 0xFFF4FAF8);
        centered(g, error.isEmpty() ? "Scroll or + and - resize · Arrow keys nudge" : error, -30, error.isEmpty() ? 0xFFB4C6C7 : 0xFFFF9990);
        centered(g, chosen.name + " · " + now.size() + "%", -8, 0xFFFFDA87);
        super.extractRenderState(g);
    }
    private int color(Part part) { return part != chosen ? PanelGrab.IDLE : grab != null ? PanelGrab.BUSY : PanelGrab.CHOSEN; }
    private void centered(GuiGraphicsExtractor g, String text, int row, int color) {
        g.text(font, text, (width - font.width(text)) / 2, height / 2 + row, color, true);
    }
}
