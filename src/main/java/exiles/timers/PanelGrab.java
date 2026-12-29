package exiles.timers;

import exiles.timers.TimerHud.Panel;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A panel that is being dragged. A panel grows away from the corner of the screen it is placed at,
 * so that corner stays where it is and the square at the opposite one resizes it.
 */
public record PanelGrab(boolean resizing, double grabX, double grabY, int fixedX, int fixedY, int startSize) {
    public static final int IDLE = 0xFF4A5F66, CHOSEN = 0xFF66CABB, BUSY = 0xFF90F1AF, READY = 0xFFFFDA87;

    private static int handleX(Panel at, String corner) { return corner.endsWith("right") ? at.left() - 2 : at.left() + at.width() + 2; }
    private static int handleY(Panel at, String corner) { return corner.startsWith("bottom") ? at.top() - 2 : at.top() + at.height() + 2; }
    public static boolean onHandle(Panel at, String corner, double x, double y) {
        return Math.abs(x - handleX(at, corner)) <= 6 && Math.abs(y - handleY(at, corner)) <= 6;
    }

    /** Starts resizing, or null when the mouse is not on the square. */
    public static PanelGrab handle(Panel at, String corner, double x, double y) {
        if (!onHandle(at, corner, x, y)) return null;
        int fixedX = corner.endsWith("right") ? at.left() + at.width() : at.left(), fixedY = corner.startsWith("bottom") ? at.top() + at.height() : at.top();
        return new PanelGrab(true, x - fixedX, y - fixedY, fixedX, fixedY, at.size());
    }
    /** Starts moving, or null when the mouse is not on the panel. */
    public static PanelGrab body(Panel at, double x, double y) {
        return at.contains(x, y) ? new PanelGrab(false, x - at.left(), y - at.top(), at.left(), at.top(), at.size()) : null;
    }
    public int size(double x, double y) { return PanelSize.dragged(startSize, grabX, grabY, x - fixedX, y - fixedY); }
    /** For a panel whose height follows its contents, so only the width shows the size. */
    public int sizeByWidth(double x) { return PanelSize.dragged(startSize, grabX, 0, x - fixedX, 0); }
    public TimerPlace place(Panel at, double x, double y, int screenWidth, int screenHeight) {
        return TimerPlace.of(TimerPlace.snap((int) Math.round(x - grabX), at.width(), screenWidth),
                TimerPlace.snap((int) Math.round(y - grabY), at.height(), screenHeight), at.width(), at.height(), screenWidth, screenHeight);
    }

    public static void frame(GuiGraphicsExtractor g, Panel at, int color) {
        g.fill(at.left() - 2, at.top() - 2, at.left() + at.width() + 2, at.top() + at.height() + 2, color);
        g.fill(at.left() - 1, at.top() - 1, at.left() + at.width() + 1, at.top() + at.height() + 1, 0xFF19242A);
    }
    public static void drawHandle(GuiGraphicsExtractor g, Panel at, String corner, int color) {
        int x = handleX(at, corner), y = handleY(at, corner);
        g.fill(x - 4, y - 4, x + 4, y + 4, 0xFF10181D);
        g.fill(x - 3, y - 3, x + 3, y + 3, color);
    }
    /** Shows the size next to the panel while it changes. */
    public static void drawSize(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Panel at, int screenWidth, int screenHeight) {
        String text = at.size() + "%";
        int width = font.width(text), x = Math.clamp(at.left() + (at.width() - width) / 2, 4, Math.max(4, screenWidth - width - 4));
        int y = at.top() >= 18 ? at.top() - 14 : Math.min(at.top() + at.height() + 6, screenHeight - 12);
        g.fill(x - 4, y - 2, x + width + 4, y + 10, 0xE010181D);
        g.text(font, text, x, y, READY, true);
    }
}
