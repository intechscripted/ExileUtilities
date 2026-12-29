package exiles.pins;

import net.minecraft.client.Minecraft;
import xaero.map.WorldMapSession;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;

/** Optional Xaero's World Map features. Only reach this class through {@link XaeroSupport}. */
final class XaeroMap {
    private XaeroMap() {}

    static void refreshWaypoints() {
        if (SupportMods.minimap()) SupportMods.xaeroMinimap.requestWaypointsRefresh();
    }

    static String open(int x, int z) {
        var mc = Minecraft.getInstance();
        var session = WorldMapSession.getCurrentSession();
        if (mc.player == null || session == null || !session.isUsable()) return "Wait for Xaero's World Map to load.";
        var map = new GuiMap(null, null, session.getMapProcessor(), mc.getCameraEntity());
        boolean centred = centre(map, x, z);
        mc.gui.setScreen(map);
        return centred ? "" : "Opened Xaero's World Map at your position. Look for X " + x + ", Z " + z + ".";
    }

    /** The map has no public way to choose a starting point: it moves to the player unless this flag is cleared. */
    static boolean centre(GuiMap map, int x, int z) {
        try {
            var cameraX = GuiMap.class.getDeclaredField("cameraX");
            var cameraZ = GuiMap.class.getDeclaredField("cameraZ");
            var follow = GuiMap.class.getDeclaredField("attachedCamera");
            var reset = GuiMap.class.getDeclaredField("shouldResetCameraPos");
            for (var field : new java.lang.reflect.Field[]{cameraX, cameraZ, follow, reset}) field.setAccessible(true);
            cameraX.setDouble(map, x + 0.5);
            cameraZ.setDouble(map, z + 0.5);
            follow.setBoolean(null, false);
            reset.setBoolean(map, false);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
