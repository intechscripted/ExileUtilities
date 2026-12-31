package exiles.pins;

import exiles.map.MapBook;
import exiles.pages.MineBoundsWorld;
import exiles.timers.Settings;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** An on-screen arrow for the destination, and a beacon beam except in Charted, which has its own. */
public final class DestinationGuide {
    /** The colour is opaque ARGB. */
    public record Target(String name, int x, int y, int z, int color) {
        public boolean samePlace(Target other) { return other != null && x == other.x && y == other.y && z == other.z; }
    }
    private static final int ARRIVED = 4, SIZE = 26, AHEAD = 0xFF90F1AF, PANEL = 0x8010151A;
    /** Shades of grey, tinted when drawn. */
    private static final Identifier ARROW = Identifier.fromNamespaceAndPath("exiles_utilities", "textures/gui/guide_arrow.png");
    /** From Xaero's, newest first. */
    private static List<Target> targets = List.of();
    /** The waypoint that Charted is leading to. The arrow prefers it. */
    private static Target charted;

    private static final Arrival ARRIVAL = new Arrival();
    /** The destination that only this mod keeps, or null. */
    private static Target own;

    private DestinationGuide() {}

    public static void register() {
        LevelRenderEvents.COLLECT_SUBMITS.register(DestinationGuide::beams);
        ClientTickEvents.END_CLIENT_TICK.register(DestinationGuide::tick);
    }
    private static void tick(Minecraft mc) {
        var point = MapBook.destination();
        if (point == null || mc.player == null || mc.level == null || !MineBoundsWorld.onServer() || mc.level.dimension() != Level.OVERWORLD || MineBoundsWorld.lobby(mc.level)) {
            own = null;
            return;
        }
        if (own == null || !own.name().equals(point.name()) || own.x() != point.x() || own.y() != point.y() || own.z() != point.z())
            own = new Target(point.name(), point.x(), point.y(), point.z(), 0xFF000000 | point.color());
        ARRIVAL.keep(List.of(own));
        if (!ARRIVAL.reached(own, own.x() + 0.5 - mc.player.getX(), own.y() - mc.player.getY(), own.z() + 0.5 - mc.player.getZ())) return;
        MapBook.destination(null);
        arrived(own.name());
        own = null;
    }
    static void show(List<Target> next) { targets = next; }
    static void showCharted(Target next) { charted = next; }
    /** The destination that the arrow and the path lead to, or null. */
    public static Target current() { return own != null ? own : charted != null ? charted : targets.isEmpty() ? null : targets.getFirst(); }
    static void arrived(String name) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendOverlayMessage(Component.literal("Arrived at " + name));
    }

    private static boolean active(Minecraft mc, Settings.Feature feature) {
        return mc.player != null && mc.level != null && Settings.active.enabled(feature);
    }

    private static void beams(LevelSubmitContext context) {
        var mc = Minecraft.getInstance();
        if (targets.isEmpty() && own == null || !active(mc, Settings.Feature.GUIDE_BEAM)) return;
        var lit = new ArrayList<>(targets);
        if (own != null) lit.add(own);
        var state = context.levelState();
        var camera = state.cameraRenderState.pos;
        double limit = Math.max(32, mc.options.getEffectiveRenderDistance() * 16 * 0.6);
        float time = Math.floorMod(state.gameTime, 40) + state.worldPartialTicks;
        var pose = context.poseStack();
        for (var target : lit) {
            // Charted draws its own beam there.
            if (charted != null && charted.x() == target.x() && charted.z() == target.z()) continue;
            double dx = target.x() + 0.5 - camera.x, dz = target.z() + 0.5 - camera.z, distance = Math.hypot(dx, dz);
            if (distance < ARRIVED) continue;
            // Beyond the render distance, stand the beam closer in the same direction so that it stays in view.
            double pull = pull(distance, limit);
            float width = (float) Math.max(1, distance * pull / 40);
            pose.pushPose();
            pose.translate(dx * pull - 0.5, mc.level.getMinY() - camera.y, dz * pull - 0.5);
            BeaconRenderer.submitBeaconBeam(pose, context.submitNodeCollector(), BeaconRenderer.BEAM_LOCATION,
                    1, time, 0, BeaconRenderer.MAX_RENDER_Y, target.color(), 0.25F * width, 0.35F * width);
            pose.popPose();
        }
    }

    public static void hud(GuiGraphicsExtractor g) {
        var target = current();
        var mc = Minecraft.getInstance();
        if (target == null || !active(mc, Settings.Feature.GUIDE_ARROW)) return;
        var camera = mc.gameRenderer.mainCamera();
        double dx = target.x() + 0.5 - camera.position().x, dz = target.z() + 0.5 - camera.position().z, distance = Math.hypot(dx, dz);
        double height = target.y() - mc.player.getY();
        // Right above or below, say how far instead of pointing anywhere.
        boolean over = distance < ARRIVED;
        if (over && Math.abs(height) <= Arrival.HEIGHT) return;
        float turn = turn(dx, dz, camera.yRot());
        // Blend to green over the last few degrees.
        int color = ARGB.srgbLerp(Math.clamp((30 - Math.abs(turn)) / 20, 0F, 1F), target.color(), AHEAD);
        String name = mc.font.plainSubstrByWidth(target.name(), 150), away = over ? Math.round(Math.abs(height)) + (height < 0 ? "m below" : "m above") : Math.round(distance) + "m";
        int gap = 5, width = mc.font.width(name) + gap + mc.font.width(away);
        int x = g.guiWidth() / 2, y = g.guiHeight() / 5, left = x - width / 2;

        g.fill(left - 5, y + 14, left + width + 5, y + 27, PANEL);
        g.fill(left - 6, y + 15, left - 5, y + 26, PANEL);
        g.fill(left + width + 5, y + 15, left + width + 6, y + 26, PANEL);
        g.text(mc.font, name, left, y + 17, 0xFFFFFFFF, true);
        g.text(mc.font, away, left + width - mc.font.width(away), y + 17, color, true);

        if (over) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate((float) Math.toRadians(turn));
        g.blit(GuiPipeline.TEXTURED, ARROW, -SIZE / 2, -SIZE / 2, 0, 0, SIZE, SIZE, 96, 96, 96, 96, color);
        pose.popMatrix();
    }

    static double pull(double distance, double limit) { return distance > limit ? limit / distance : 1; }

    /** Degrees to turn right to face the target. Negative means left. */
    static float turn(double dx, double dz, float yaw) {
        return Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - yaw);
    }
}
