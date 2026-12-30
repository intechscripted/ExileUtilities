package exiles.paths;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import exiles.timers.Settings;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SnowLayerBlock;

/** Draws the way as a ribbon of moving arrows that lies on the ground. */
final class PathLine {
    /** Shades of grey, tinted when drawn. Half a block wide and one block long, with the pixels of every other block. */
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("exiles_utilities", "textures/gui/guide_path.png");
    private static final double AHEAD = 80, FADE = 24, SPACING = 0.5, SPEED = 1.25;
    private static final float HALF = 0.25F;
    private static final int LIGHT = 15728880;
    /** Points along the next part of the way, with the direction across the ribbon. */
    private static double[] x = {}, y = {}, z = {}, along = {};
    private static float[] sideX = {}, sideZ = {};
    private static int count;
    private static Route made;
    private static double madeAt;

    private PathLine() {}
    static void reset() { made = null; }

    static void submit(LevelSubmitContext context) {
        var mc = Minecraft.getInstance();
        var route = PathGuide.route();
        if (route == null || mc.level == null || !Settings.active.enabled(Settings.Feature.PATH_GROUND)) return;
        var state = context.levelState();
        double progress = PathGuide.progress(state.worldPartialTicks);
        if (made != route || Math.abs(progress - madeAt) > 8) make(mc, route, progress);
        if (count < 2) return;
        var camera = state.cameraRenderState.pos;
        int at = Arrays.binarySearch(along, 0, count, progress), from = Math.max(0, at < 0 ? -at - 2 : at);
        int color = ARGB.srgbLerp(0.15F, PathGuide.color(), 0xFFFFFFFF);
        double shift = System.nanoTime() / 1e9 * SPEED % 1 + Math.floor(progress), end = along[count - 1];
        // Relative to a near point, so that far coordinates keep their precision.
        double ox = x[from], oy = y[from], oz = z[from];
        var pose = context.poseStack();
        pose.pushPose();
        pose.translate(ox - camera.x, oy - camera.y, oz - camera.z);
        context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.beaconBeam(TEXTURE, true), (matrix, out) -> {
            for (int i = from; i + 1 < count; i++) {
                int a = fade(color, along[i], progress, end), b = fade(color, along[i + 1], progress, end);
                if (a >>> 24 == 0 && b >>> 24 == 0) continue;
                // Higher when further away, where the ground would flicker through.
                float lift = (float) (0.02 + Math.hypot(x[i] - camera.x, z[i] - camera.z) * 0.0012);
                float va = (float) (along[i] - shift), vb = (float) (along[i + 1] - shift);
                corner(out, matrix, i, HALF, lift, a, 1, va, ox, oy, oz);
                corner(out, matrix, i + 1, HALF, lift, b, 1, vb, ox, oy, oz);
                corner(out, matrix, i + 1, -HALF, lift, b, 0, vb, ox, oy, oz);
                corner(out, matrix, i, -HALF, lift, a, 0, va, ox, oy, oz);
            }
        });
        pose.popPose();
    }
    private static void corner(VertexConsumer out, PoseStack.Pose pose, int i, float side, float lift, int color, float u, float v, double ox, double oy, double oz) {
        out.addVertex(pose, (float) (x[i] - ox) + sideX[i] * side, (float) (y[i] - oy) + lift, (float) (z[i] - oz) + sideZ[i] * side)
                .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT).setNormal(pose, 0, 1, 0);
    }
    /** Clear at the player's feet and at the far end. */
    private static int fade(int color, double along, double progress, double end) {
        double near = Math.clamp((along - progress - 0.7) / 1.5, 0, 1), far = end - progress > AHEAD - 20 ? Math.clamp((end - along) / FADE, 0, 1) : 1;
        return ARGB.color((int) (255 * near * far), color);
    }

    private static void make(Minecraft mc, Route route, double progress) {
        made = route;
        madeAt = progress;
        count = 0;
        double end = Math.min(route.length(), progress + AHEAD);
        for (int i = route.at(Math.max(0, progress - 10)); i + 1 < route.x.length && route.along[i] < end; i++) {
            double size = route.along[i + 1] - route.along[i];
            int parts = (int) Math.ceil(size / SPACING);
            for (int p = 0; p < parts; p++) {
                double t = (double) p / parts;
                add(mc, route.x[i] + (route.x[i + 1] - route.x[i]) * t, route.y[i] + (route.y[i + 1] - route.y[i]) * t, route.z[i] + (route.z[i + 1] - route.z[i]) * t,
                        route.along[i] + size * t, route.water[i]);
            }
        }
        if (end == route.length()) {
            int last = route.x.length - 1;
            add(mc, route.x[last], route.y[last], route.z[last], route.along[last], route.water[last]);
        }
        for (int i = 0; i < count; i++) {
            // On a vertical part, the neighbours give the direction.
            int a = i, b = i;
            while (a > 0 && Math.hypot(x[i] - x[a], z[i] - z[a]) < 0.05) a--;
            while (b < count - 1 && Math.hypot(x[i] - x[b], z[i] - z[b]) < 0.05) b++;
            double inX = x[i] - x[a], inZ = z[i] - z[a], outX = x[b] - x[i], outZ = z[b] - z[i], in = Math.hypot(inX, inZ), out = Math.hypot(outX, outZ);
            if (in > 1e-6) { inX /= in; inZ /= in; }
            if (out > 1e-6) { outX /= out; outZ /= out; }
            double dx = inX + outX, dz = inZ + outZ, size = Math.hypot(dx, dz);
            if (size < 1e-6) { dx = outX; dz = outZ; size = Math.max(1e-6, Math.hypot(dx, dz)); }
            // Keeps the ribbon equally wide around a corner.
            double wide = in > 1e-6 && out > 1e-6 ? Math.min(1.5, 2 / size) : 1;
            sideX[i] = (float) (-dz / size * wide);
            sideZ[i] = (float) (dx / size * wide);
        }
    }
    private static void add(Minecraft mc, double px, double py, double pz, double distance, boolean water) {
        if (count == x.length) {
            int more = Math.max(256, count * 2);
            x = Arrays.copyOf(x, more); y = Arrays.copyOf(y, more); z = Arrays.copyOf(z, more); along = Arrays.copyOf(along, more);
            sideX = Arrays.copyOf(sideX, more); sideZ = Arrays.copyOf(sideZ, more);
        }
        x[count] = px; y[count] = water ? py - 0.08 : surface(mc, px, py, pz); z[count] = pz; along[count++] = distance;
    }
    /** The way counts in half blocks. This gives the exact top of stairs, paths, carpets and snow. */
    private static double surface(Minecraft mc, double px, double py, double pz) {
        double best = Double.NEGATIVE_INFINITY;
        for (double probe = py + 0.01; probe > py - 0.6 && best < py - 0.6; probe -= 0.5) {
            var at = BlockPos.containing(px, probe, pz);
            var state = mc.level.getBlockState(at);
            boolean cover = state.getBlock() instanceof CarpetBlock || state.getBlock() instanceof SnowLayerBlock;
            var shape = cover ? state.getShape(mc.level, at) : state.getCollisionShape(mc.level, at);
            if (shape.isEmpty()) continue;
            double lx = px - at.getX(), lz = pz - at.getZ();
            for (var box : shape.toAabbs()) if (lx >= box.minX && lx <= box.maxX && lz >= box.minZ && lz <= box.maxZ) best = Math.max(best, at.getY() + box.maxY);
        }
        return Math.abs(best - py) <= 0.6 ? best : py;
    }
}
