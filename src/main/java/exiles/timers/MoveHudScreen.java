package exiles.timers;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.combat.CombatHud;
import exiles.items.CraftHud;
import exiles.items.CraftPins;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the timers and the pinned crafts to any place on the screen, and make each one larger or smaller. */
public final class MoveHudScreen extends Screen {
    private static final int KEYPAD_MINUS = 86;

    private final Screen parent;
    private Settings draft = Settings.active;
    private TimerPlace crafts = CraftPins.place();
    private int craftSize = CraftPins.size();
    /** The panel that was used last. The keys and the size buttons change it. */
    private boolean craftsChosen;
    private PanelGrab grab;
    private String error = "";

    public MoveHudScreen(Screen parent) {
        super(Component.literal("Move and resize timers and crafts"));
        this.parent = parent;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!CombatHud.on(minecraft)) minecraft.gui.setScreen(null); }
    /** The game stays clear behind the panels. */
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    @Override protected void init() {
        int x = width / 2 - 102, y = height / 2;
        button("-", x, y - 14, 20, () -> resize(-PanelSize.STEP));
        button("+", x + 184, y - 14, 20, () -> resize(PanelSize.STEP));
        button("Reset both", x, y + 16, 100, () -> {
            draft = draft.withCorner("top-left").withSize(PanelSize.NORMAL);
            crafts = null;
            craftSize = PanelSize.NORMAL;
            error = "";
        });
        button("Done", x + 104, y + 16, 100, this::onClose);
    }
    private void button(String label, int x, int y, int width, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, width, 20).build());
    }

    /** Every timer that is switched on, also those too far from opening to show in game. */
    private List<Schedule.Entry> rows() {
        var rows = TimerList.hudEntries(System.currentTimeMillis() / 1000, draft.withWarning(-1));
        return rows.isEmpty() ? List.of(new Schedule.Entry("Example timer opens in 1:00:00", false, 3600)) : rows;
    }
    private TimerHud.Panel panel(boolean craft) {
        return craft ? CraftHud.panel(font, crafts, craftSize, width, height) : TimerHud.panel(font, rows(), draft, width, height);
    }
    private String corner(boolean craft) { return craft ? CraftHud.corner(crafts) : draft.corner(); }
    private void place(TimerPlace place) {
        if (craftsChosen) crafts = place;
        else draft = draft.withPlace(place);
        error = "";
    }
    private void size(int value) {
        if (craftsChosen) craftSize = value;
        else draft = draft.withSize(value);
        error = "";
    }
    private void resize(int by) { size(PanelSize.of(panel(craftsChosen).size() + by)); }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (!event.isLeftMouse()) return false;
        // Squares first, so one is never blocked by the other panel.
        for (boolean square : new boolean[]{true, false}) for (boolean craft : new boolean[]{true, false}) {
            var at = panel(craft);
            grab = square ? PanelGrab.handle(at, corner(craft), event.x(), event.y()) : PanelGrab.body(at, event.x(), event.y());
            if (grab == null) continue;
            craftsChosen = craft;
            return true;
        }
        return false;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (grab == null) return super.mouseDragged(event, dx, dy);
        if (grab.resizing()) size(grab.size(event.x(), event.y()));
        else place(grab.place(panel(craftsChosen), event.x(), event.y(), width, height));
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        grab = null;
        return super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0 && grab == null) for (boolean craft : new boolean[]{true, false}) {
            if (!panel(craft).contains(x, y)) continue;
            craftsChosen = craft;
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
        var at = panel(craftsChosen);
        place(TimerPlace.of(TimerPlace.fit(at.left() + dx, at.width(), width), TimerPlace.fit(at.top() + dy, at.height(), height), at.width(), at.height(), width, height));
        return true;
    }
    @Override public void onClose() {
        try {
            if (error.isEmpty()) {
                if (!draft.equals(Settings.active)) draft.save();
                CraftPins.adjust(crafts, craftSize);
                CraftPins.store();
            }
            minecraft.gui.setScreen(parent);
        } catch (IOException e) { error = "Could not save this. Press Done again to leave without saving."; }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x50000000);
        var timers = panel(false);
        PanelGrab.frame(g, timers, color(false));
        TimerHud.draw(g, font, rows(), timers, draft.corner().endsWith("right"));
        handle(g, timers, false);
        g.nextStratum();
        var craft = panel(true);
        PanelGrab.frame(g, craft, color(true));
        CraftHud.draw(g, font, craft);
        handle(g, craft, true);
        g.nextStratum();
        var chosen = craftsChosen ? craft : timers;
        // The box in the middle would hide a panel that is dragged there.
        if (grab != null) {
            if (grab.resizing()) PanelGrab.drawSize(g, font, chosen, width, height);
            return;
        }
        g.fill(width / 2 - 124, height / 2 - 52, width / 2 + 124, height / 2 + 44, 0xE010181D);
        centered(g, "Drag to move · Drag the square to resize", -44, 0xFFF4FAF8);
        centered(g, error.isEmpty() ? "Scroll or + and - resize · Arrow keys nudge" : error, -30, error.isEmpty() ? 0xFFB4C6C7 : 0xFFFF9990);
        centered(g, (craftsChosen ? "Pinned crafts · " : "Timers · ") + chosen.size() + "%", -8, 0xFFFFDA87);
        super.extractRenderState(g);
    }
    private int color(boolean craft) { return craft != craftsChosen ? PanelGrab.IDLE : grab != null ? PanelGrab.BUSY : PanelGrab.CHOSEN; }
    private void handle(GuiGraphicsExtractor g, TimerHud.Panel at, boolean craft) {
        boolean ready = grab == null ? PanelGrab.onHandle(at, corner(craft), g.mouseX(), g.mouseY()) : craft == craftsChosen && grab.resizing();
        PanelGrab.drawHandle(g, at, corner(craft), ready ? PanelGrab.READY : color(craft));
    }
    private void centered(GuiGraphicsExtractor g, String text, int row, int color) {
        g.text(font, text, (width - font.width(text)) / 2, height / 2 + row, color, true);
    }
}
