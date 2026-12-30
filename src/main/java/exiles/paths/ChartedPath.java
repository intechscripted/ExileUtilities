package exiles.paths;

import com.voxelsprout.common.ui.Gfx;

/** Lines in Charted's own drawing. */
public final class ChartedPath {
    private ChartedPath() {}

    public static void draw(Gfx g, MapLine.Placer placer, MapLine.Frame frame, double width) {
        var pose = g.pose();
        MapLine.draw(placer, frame, width, (x1, y1, x2, y2, wide, color) -> {
            pose.pushMatrix();
            pose.translate((float) x1, (float) y1);
            pose.rotate((float) Math.atan2(y2 - y1, x2 - x1));
            // Half a width longer at both ends, so that corners close.
            pose.translate((float) (-wide / 2), (float) (-wide / 2));
            pose.scale((float) (Math.hypot(x2 - x1, y2 - y1) + wide), (float) wide);
            g.fill(0, 0, 1, 1, color);
            pose.popMatrix();
        });
    }
}
