package exiles.map;

import exiles.pages.MineBoundsWorld;
import exiles.paths.ChunkReader;
import exiles.timers.Settings;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;

/** Where the player is on the map, and what is around them under a roof. Reading blocks is limited to a small part of each tick. */
public final class Surveyor {
    private static final long TIME = 800_000;
    private static final int OPEN = 100_000, CAVE_RANGE = 5;
    private static final ChunkReader below = new ChunkReader();
    private static ExecutorService worker;
    private static ClientLevel level;
    private static Terrain land, cave;
    private static int ceiling = OPEN, ticks, dark;

    private Surveyor() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(Surveyor::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            leave();
            if (worker == null) return;
            worker.shutdown();
            try { worker.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
    }
    static ExecutorService worker() {
        if (worker == null) worker = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task, "ExileUtilities map");
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
        return worker;
    }

    /** True in the main world, where the map applies. */
    static boolean here(Minecraft mc) { return exiles.pins.MapSupport.own() && mainWorld(mc); }
    /** The same, also while another map mod is in use. */
    static boolean mainWorld(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.level.dimension() == Level.OVERWORLD && MineBoundsWorld.onServer() && !MineBoundsWorld.lobby(mc.level);
    }
    /** The world's surface. It can be looked at from the lobby as well. */
    static Terrain land() {
        if (land == null) { var map = land = new Terrain(true); worker().execute(map::open); }
        return land;
    }
    /** The large map was opened. */
    static void busy() { Artist.scene().busy(true); }
    /** The large map was closed. */
    static void rest() {
        // Minecraft can remove the open screen after its client-stopping callback has shut the worker down.
        if (worker != null && worker.isShutdown()) { Artist.scene().busy(false); return; }
        var map = land();
        worker().execute(() -> { Artist.scene().busy(false); map.rest(); });
    }

    /** The surroundings under a roof, or null in the open. */
    static Terrain cave() { return ceiling == OPEN ? null : cave; }

    private static void leave() {
        below.start(null);
        level = null;
        ceiling = OPEN;
        cave = null;
    }
    private static double ground = Double.NaN;
    private static long groundAt;
    /** Where the player is on the map. From the side, someone in the air would be drawn over other land, so this is the place below them. */
    static net.minecraft.world.phys.Vec3 standing(Minecraft mc, float partial) {
        var feet = mc.player.getPosition(partial);
        long now = System.nanoTime();
        double passed = (now - groundAt) / 1e9;
        groundAt = now;
        int top = land().height(feet.x, feet.z);
        if (top != Terrain.NONE) {
            // Close to the ground it is exact. In the air, trees and houses below do not make it jump.
            if (Double.isNaN(ground) || feet.y <= top + 1.5 || passed > 1) ground = top + 1;
            else ground += (top + 1 - ground) * (1 - Math.exp(-passed / 0.35));
        }
        return Double.isNaN(ground) || feet.y <= ground || top != Terrain.NONE && feet.y <= top + 1.5 ? feet : new net.minecraft.world.phys.Vec3(feet.x, ground, feet.z);
    }
    private static void tick(Minecraft mc) {
        ticks++;
        // Before the first world, there may be no models yet.
        if (mc.level != null && BlockPaint.outdated(mc)) { below.again(); Artist.undress(); }
        if (!here(mc)) {
            if (level != null) leave();
            return;
        }
        if (mc.level != level) {
            if (level != null) leave();
            level = mc.level;
        }
        // The heights are ready before somebody opens the map.
        land();
        if (ticks % 5 == 0) roof(mc);
        if (ceiling != OPEN) {
            var under = cave;
            int top = ceiling;
            below.read(mc, TIME, CAVE_RANGE, chunk -> under.put(BlockPaint.read(mc, level, chunk, top)));
        }
    }
    /** Shows what is around the player when no light from the sky reaches them. */
    private static void roof(Minecraft mc) {
        int feet = (int) Math.floor(mc.player.getY() + 0.01);
        boolean covered = Settings.active.enabled(Settings.Feature.MAP_CAVES) && level.getBrightness(LightLayer.SKY, BlockPos.containing(mc.player.getX(), feet + 1, mc.player.getZ())) == 0;
        // A doorway or a tree does not count.
        dark = covered ? Math.min(dark + 1, 6) : Math.max(dark - 1, 0);
        if (dark < (ceiling == OPEN ? 4 : 1)) {
            if (ceiling != OPEN) { ceiling = OPEN; below.start(null); cave = null; }
            return;
        }
        if (ceiling != OPEN && Math.abs(ceiling - feet - 3) <= 2) return;
        ceiling = feet + 3;
        if (cave == null) cave = new Terrain(false);
        below.start(level);
    }
}
