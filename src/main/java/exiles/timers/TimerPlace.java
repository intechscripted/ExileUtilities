package exiles.timers;

/** A position the player chose, as the gap to the nearest corner, so it still fits after a resize. */
public record TimerPlace(String corner, int x, int y) {
    public static TimerPlace of(int left, int top, int width, int height, int screenWidth, int screenHeight) {
        boolean right = left + width / 2 > screenWidth / 2, bottom = top + height / 2 > screenHeight / 2;
        return new TimerPlace((bottom ? "bottom-" : "top-") + (right ? "right" : "left"),
                right ? screenWidth - left - width : left, bottom ? screenHeight - top - height : top);
    }
    public int left(int width, int screenWidth) { return fit(corner.endsWith("right") ? screenWidth - width - x : x, width, screenWidth); }
    public int top(int height, int screenHeight) { return fit(corner.startsWith("bottom") ? screenHeight - height - y : y, height, screenHeight); }

    /** Keeps the panel on the screen and lines it up with the edges when it is close to one. */
    static int snap(int start, int size, int screen) {
        int end = screen - size;
        return start < 8 ? Math.min(4, Math.max(0, end)) : start > end - 8 ? Math.max(0, end - 4) : start;
    }
    static int fit(int start, int size, int screen) { return Math.max(0, Math.min(start, screen - size)); }

    public String save() { return x + "," + y; }
    /** Null when there is no usable saved position. */
    public static TimerPlace parse(String corner, String saved) {
        if (saved == null) return null;
        try {
            var parts = saved.split(",", -1);
            int x = Integer.parseInt(parts[0]), y = Integer.parseInt(parts[1]);
            return parts.length == 2 && x >= 0 && y >= 0 ? new TimerPlace(corner, x, y) : null;
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) { return null; }
    }
}
