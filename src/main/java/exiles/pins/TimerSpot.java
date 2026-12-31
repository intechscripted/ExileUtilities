package exiles.pins;

import exiles.map.Minimap;
import net.minecraft.client.Minecraft;

/** Keeps the timers clear of our minimap and of Xaero's, which start in the same corner. */
public final class TimerSpot {
    record Box(int left, int top, int right, int bottom) {
        /** Adds the lines of text, such as coordinates, that Xaero's writes on the side nearer the middle of the screen. */
        Box withLines(int lines, int screenHeight) {
            return (top + bottom) / 2 < screenHeight / 2 ? new Box(left, top, right, bottom + lines * 10) : new Box(left, top - lines * 10, right, bottom);
        }
    }
    private static int lines;

    private TimerSpot() {}

    /** Xaero's draws after the timers, so they use the count from the previous frame. */
    public static void addLines(int count) { lines += count; }
    public static int takeLines() {
        int count = lines;
        lines = 0;
        return count;
    }

    /** The first text baseline for timers that would start at y, take up this height and cover left to right. */
    public static int y(int y, int height, int left, int right, int lines, int screenHeight) {
        var map = XaeroSupport.minimapBox();
        if (map != null) y = clear(y, height, left, right, map.withLines(lines, screenHeight), screenHeight);
        var own = Minimap.covers(Minecraft.getInstance().getWindow().getGuiScaledWidth(), screenHeight);
        return own == null ? y : clear(y, height, left, right, new Box(own.left(), own.top(), own.left() + own.width(), own.top() + own.height()), screenHeight);
    }

    static int clear(int y, int height, int left, int right, Box map, int screenHeight) {
        int top = y - 3;
        if (height == 0 || left >= map.right() || right <= map.left() || top >= map.bottom() || top + height <= map.top()) return y;
        int below = map.bottom() + 6, above = map.top() - height;
        boolean topHalf = (map.top() + map.bottom()) / 2 < screenHeight / 2;
        if (topHalf && below + height <= screenHeight) return below;
        return !topHalf && above >= 3 ? above : y;
    }
}
