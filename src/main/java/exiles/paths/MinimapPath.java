package exiles.paths;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import xaero.common.graphics.CustomRenderTypes;
import xaero.lib.client.graphics.XaeroBufferProvider;

/** Lines in Xaero's own drawing, all in one draw. Its fill would start a new draw for each line. */
public final class MinimapPath {
    private MinimapPath() {}

    public static void draw(PoseStack.Pose pose, XaeroBufferProvider buffers, MapLine.Placer placer, MapLine.Frame frame) {
        lines(pose, buffers, CustomRenderTypes.COLORED_WAYPOINTS_BGS, placer, frame, 3);
    }

    static void lines(PoseStack.Pose pose, XaeroBufferProvider buffers, RenderType type, MapLine.Placer placer, MapLine.Frame frame, double width) {
        VertexConsumer out = buffers.getBuffer(type);
        MapLine.draw(placer, frame, width, (x1, y1, x2, y2, wide, color) -> {
            double dx = x2 - x1, dy = y2 - y1, size = Math.hypot(dx, dy);
            if (size < 1e-6) return;
            // Half a width longer at both ends, so that corners close.
            dx *= wide / 2 / size;
            dy *= wide / 2 / size;
            out.addVertex(pose, (float) (x1 - dx - dy), (float) (y1 - dy + dx), 0).setColor(color);
            out.addVertex(pose, (float) (x2 + dx - dy), (float) (y2 + dy + dx), 0).setColor(color);
            out.addVertex(pose, (float) (x2 + dx + dy), (float) (y2 + dy - dx), 0).setColor(color);
            out.addVertex(pose, (float) (x1 - dx + dy), (float) (y1 - dy - dx), 0).setColor(color);
        });
        buffers.endBatch(type);
    }
}
