package exiles.timers;

import exiles.pins.TimerSpot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Positions and draws the timer panel, both in game and on the Move timers screen. */
public final class TimerHud {
    record Panel(int left, int top, int width, int height) {
        boolean contains(double x, double y) { return x >= left && x < left + width && y >= top && y < top + height; }
    }
    private static int mapLines;

    private TimerHud() {}

    /** Call once per frame, before Xaero's draws. */
    public static void nextFrame() { mapLines = TimerSpot.takeLines(); }

    public static void draw(GuiGraphicsExtractor g, List<Schedule.Entry> rows, Settings cfg) {
        var mc = Minecraft.getInstance();
        if (rows.isEmpty() || mc.gui.screen() instanceof MoveTimersScreen) return;
        draw(g, mc.font, rows, panel(mc.font, rows, cfg, g.guiWidth(), g.guiHeight()), cfg.corner().endsWith("right"));
    }

    static Panel panel(Font font, List<Schedule.Entry> rows, Settings cfg, int screenWidth, int screenHeight) {
        int text = 0;
        for (var row : rows) text = Math.max(text, font.width(row.text()));
        int width = text + 8, height = rows.size() * 15 - 1;
        if (cfg.place() != null) return new Panel(cfg.place().left(width, screenWidth), cfg.place().top(height, screenHeight), width, height);
        // Reserve the potion icon and its countdown even when the booster is inactive.
        int y = cfg.corner().startsWith("bottom") ? screenHeight - 6 - 15 * rows.size() : cfg.corner().equals("top-left") ? 38 : 8;
        int left = cfg.corner().endsWith("right") ? Math.max(2, screenWidth - text - 12) : 4;
        return new Panel(left, TimerSpot.y(y, rows.size(), left, left + width, mapLines, screenHeight) - 3, width, height);
    }

    static void draw(GuiGraphicsExtractor g, Font font, List<Schedule.Entry> rows, Panel at, boolean right) {
        int y = at.top() + 3;
        for (var row : rows) {
            int width = font.width(row.text()), x = right ? at.left() + at.width() - 4 - width : at.left() + 4;
            g.fill(x - 4, y - 3, x + width + 4, y + 11, 0xB010151A);
            g.text(font, row.text(), x, y, row.open() ? 0xFF90F1AF : 0xFFFFDA87, true);
            y += 15;
        }
    }
}
