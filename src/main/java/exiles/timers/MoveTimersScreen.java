package exiles.timers;

import exiles.combat.CombatHud;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the timers to any place on the screen. */
public final class MoveTimersScreen extends Screen {
    private final Screen parent;
    private Settings draft = Settings.active;
    private boolean dragging;
    private double grabX, grabY;
    private String error = "";

    public MoveTimersScreen(Screen parent) {
        super(Component.literal("Move timers"));
        this.parent = parent;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (!CombatHud.on(minecraft)) minecraft.gui.setScreen(null); }
    /** The game stays clear behind the timers. */
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    @Override protected void init() {
        int x = width / 2 - 102, y = height / 2 + 6;
        addRenderableWidget(Button.builder(Component.literal("Reset"), b -> { draft = draft.withCorner("top-left"); error = ""; }).bounds(x, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 104, y, 100, 20).build());
    }

    /** Every timer that is switched on, also those too far from opening to show in game. */
    private List<Schedule.Entry> rows() {
        var rows = TimerList.hudEntries(System.currentTimeMillis() / 1000, draft.withWarning(-1));
        return rows.isEmpty() ? List.of(new Schedule.Entry("Example timer opens in 1:00:00", false, 3600)) : rows;
    }
    private TimerHud.Panel panel() { return TimerHud.panel(font, rows(), draft, width, height); }
    private void move(int left, int top, TimerHud.Panel at) {
        draft = draft.withPlace(TimerPlace.of(left, top, at.width(), at.height(), width, height));
        error = "";
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        var at = panel();
        if (!event.isLeftMouse() || !at.contains(event.x(), event.y())) return false;
        dragging = true;
        grabX = event.x() - at.left();
        grabY = event.y() - at.top();
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
        var at = panel();
        move(TimerPlace.snap((int) Math.round(event.x() - grabX), at.width(), width), TimerPlace.snap((int) Math.round(event.y() - grabY), at.height(), height), at);
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int step = event.hasShiftDown() ? 10 : 1;
        int dx = event.isRight() ? step : event.isLeft() ? -step : 0, dy = event.isDown() ? step : event.isUp() ? -step : 0;
        if (dx == 0 && dy == 0) return super.keyPressed(event);
        var at = panel();
        move(TimerPlace.fit(at.left() + dx, at.width(), width), TimerPlace.fit(at.top() + dy, at.height(), height), at);
        return true;
    }
    @Override public void onClose() {
        try {
            if (error.isEmpty() && !draft.equals(Settings.active)) draft.save();
            minecraft.gui.setScreen(parent);
        } catch (IOException e) { error = "Could not save the position. Press Done again to leave without saving."; }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x50000000);
        var rows = rows();
        var at = TimerHud.panel(font, rows, draft, width, height);
        g.fill(at.left() - 2, at.top() - 2, at.left() + at.width() + 2, at.top() + at.height() + 2, dragging ? 0xFF90F1AF : 0xFF66CABB);
        g.fill(at.left() - 1, at.top() - 1, at.left() + at.width() + 1, at.top() + at.height() + 1, 0xFF19242A);
        TimerHud.draw(g, font, rows, at, draft.corner().endsWith("right"));
        centered(g, "Drag the timers where you want them", -26, 0xFFF4FAF8);
        centered(g, error.isEmpty() ? "Arrow keys nudge · Shift moves further" : error, -12, error.isEmpty() ? 0xFFB4C6C7 : 0xFFFF9990);
        super.extractRenderState(g);
    }
    private void centered(GuiGraphicsExtractor g, String text, int row, int color) {
        g.text(font, text, (width - font.width(text)) / 2, height / 2 + row, color, true);
    }
}
