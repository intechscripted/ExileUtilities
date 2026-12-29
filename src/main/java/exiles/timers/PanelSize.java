package exiles.timers;

/** Sizes of the panels that the player can resize, in percent. */
public final class PanelSize {
    public static final int NORMAL = 100, STEP = 5;
    private static final int MIN = 50, MAX = 200;

    private PanelSize() {}

    /** The nearest size that can be chosen. */
    public static int of(double percent) { return (int) Math.clamp(Math.round(percent / STEP) * STEP, MIN, MAX); }
    /** Normal size when nothing usable is saved. */
    static int parse(String saved) {
        try { return saved == null ? NORMAL : of(Integer.parseInt(saved)); }
        catch (NumberFormatException e) { return NORMAL; }
    }
    public static int scaled(int length, int size) { return Math.ceilDiv(length * size, 100); }
    /** The chosen size, or the largest one that still fits on the screen. */
    public static int fit(int size, int width, int height, int screenWidth, int screenHeight) {
        return Math.max(1, Math.min(size, Math.min(100 * screenWidth / Math.max(1, width), 100 * screenHeight / Math.max(1, height))));
    }
    /** The size after dragging a corner. Both points are measured from the corner that stays in place. */
    static int dragged(int start, double grabX, double grabY, double x, double y) {
        double length = grabX * grabX + grabY * grabY;
        return length < 1 ? of(start) : of(start * (x * grabX + y * grabY) / length);
    }
}
