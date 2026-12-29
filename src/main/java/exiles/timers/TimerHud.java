package exiles.timers;

import exiles.items.HudMenu;
import exiles.pins.TimerSpot;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Positions and draws the timer panel, both in game and on the Move screen. */
public final class TimerHud {
    /** The full width and height are those at normal size. The others are what it covers on the screen. */
    public record Panel(int left, int top, int fullWidth, int fullHeight, int size) {
        public int width() { return PanelSize.scaled(fullWidth, size); }
        public int height() { return PanelSize.scaled(fullHeight, size); }
        /** Draws at the panel's size, with 0, 0 at its top left. */
        public void draw(GuiGraphicsExtractor g, Runnable contents) {
            g.pose().pushMatrix();
            g.pose().translate(left, top);
            g.pose().scale(size / 100F, size / 100F);
            contents.run();
            g.pose().popMatrix();
        }
        public boolean contains(double x, double y) { return x >= left && x < left + width() && y >= top && y < top + height(); }
    }
    private static int mapLines;
    private static Panel last;
    private static List<Schedule.Entry> shown = List.of();
    private static boolean moved;

    /** Changes the timers while a menu is open. */
    public static final HudMenu.Piece PIECE = new HudMenu.Piece() {
        protected Panel panel(Minecraft mc, int width, int height) { return TimerHud.panel(mc.font, shown, Settings.active, width, height); }
        protected void draw(GuiGraphicsExtractor g, Minecraft mc, Panel at) { TimerHud.draw(g, mc.font, shown, at, corner().endsWith("right")); }
        protected TimerPlace place() { return Settings.active.place(); }
        protected int size() { return Settings.active.size(); }
        protected String corner() { return Settings.active.corner(); }
        protected void adjust(TimerPlace place, int size) {
            var next = (place == null ? Settings.active : Settings.active.withPlace(place)).withSize(size);
            if (next.equals(Settings.active)) return;
            Settings.active = next;
            moved = true;
        }
        protected void store() throws IOException {
            if (!moved) return;
            Settings.active.save();
            moved = false;
        }
    };

    private TimerHud() {}

    /** Call once per frame, before Xaero's draws. */
    public static void nextFrame() { mapLines = TimerSpot.takeLines(); last = null; }

    /** Where the timers were drawn, or null when there are none. */
    public static Panel last() { return last; }

    public static void draw(GuiGraphicsExtractor g, List<Schedule.Entry> rows, Settings cfg) {
        var mc = Minecraft.getInstance();
        if (rows.isEmpty() || mc.gui.screen() instanceof MoveHudScreen) return;
        shown = rows;
        var at = panel(mc.font, rows, cfg, g.guiWidth(), g.guiHeight());
        if (PIECE.offer(mc)) last = at;
        else draw(g, mc.font, rows, at, cfg.corner().endsWith("right"));
    }

    static Panel panel(Font font, List<Schedule.Entry> rows, Settings cfg, int screenWidth, int screenHeight) {
        int text = 0;
        for (var row : rows) text = Math.max(text, font.width(row.text()));
        int fullWidth = text + 8, fullHeight = rows.size() * 15 - 1;
        int size = PanelSize.fit(cfg.size(), fullWidth, fullHeight, screenWidth, screenHeight);
        int width = PanelSize.scaled(fullWidth, size), height = PanelSize.scaled(fullHeight, size);
        if (cfg.place() != null) return new Panel(cfg.place().left(width, screenWidth), cfg.place().top(height, screenHeight), fullWidth, fullHeight, size);
        // Reserve the potion icon and its countdown even when the booster is inactive.
        int y = cfg.corner().startsWith("bottom") ? screenHeight - 7 - height : cfg.corner().equals("top-left") ? 38 : 8;
        int left = cfg.corner().endsWith("right") ? Math.max(2, screenWidth - width - 4) : 4;
        return new Panel(left, TimerSpot.y(y, height + 1, left, left + width, mapLines, screenHeight) - 3, fullWidth, fullHeight, size);
    }

    static void draw(GuiGraphicsExtractor g, Font font, List<Schedule.Entry> rows, Panel at, boolean right) {
        last = at;
        at.draw(g, () -> {
            int y = 3;
            for (var row : rows) {
                int width = font.width(row.text()), x = right ? at.fullWidth() - 4 - width : 4;
                g.fill(x - 4, y - 3, x + width + 4, y + 11, 0xB010151A);
                g.text(font, row.text(), x, y, row.open() ? 0xFF90F1AF : 0xFFFFDA87, true);
                y += 15;
            }
        });
    }
}
