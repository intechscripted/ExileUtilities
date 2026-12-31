package exiles.map;

import com.mojang.blaze3d.platform.InputConstants;
import exiles.pages.MineBoundsWorld;
import exiles.pins.MapSupport;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/** The keys of the map, and what it notices while the player plays. */
public final class MapKeys {
    private static KeyMapping open, closer, wider, add;
    private static boolean alive = true;

    private MapKeys() {}

    public static void register(KeyMapping.Category category) {
        var loader = FabricLoader.getInstance();
        // Other map mods already use M and B.
        boolean maps = loader.isModLoaded("xaeroworldmap") || loader.isModLoaded("charted"), pins = maps || loader.isModLoaded("xaerominimap");
        open = key("fullmap", maps ? InputConstants.KEY_N : InputConstants.KEY_M, category);
        add = key("addwaypoint", pins ? InputConstants.UNKNOWN.getValue() : InputConstants.KEY_B, category);
        closer = key("zoomin", InputConstants.KEY_RBRACKET, category);
        wider = key("zoomout", InputConstants.KEY_LBRACKET, category);
        ClientTickEvents.END_CLIENT_TICK.register(MapKeys::tick);
    }
    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities." + name, code, category));
    }
    /** M opens our map as well while it stands in for the map of another mod. */
    static boolean closes(KeyEvent event) { return open.matches(event) || MapSupport.worldMap() && event.key() == InputConstants.KEY_M; }
    /** Such as "M", for the settings. */
    public static String openName() { return open.isUnbound() ? "no key" : open.getTranslatedKeyMessage().getString(); }

    /** The full maps of the mods we support. */
    private static boolean theirs(Object screen) {
        return screen != null && (screen.getClass().getName().equals("xaero.map.gui.GuiMap") || screen.getClass().getName().equals("com.charted.client.map.WorldMapScreen"));
    }

    private static void tick(Minecraft mc) {
        boolean opens = open.consumeClick(), adds = add.consumeClick(), in = closer.consumeClick(), out = wider.consumeClick();
        MineAlarm.tick(mc);
        if (mc.player == null) return;
        if (!MapSupport.own()) {
            if (opens && mc.gui.screen() == null) MapSupport.openMap();
            return;
        }
        if (MineBoundsWorld.onServer() && theirs(mc.gui.screen())) { mc.gui.setScreen(new MapScreen()); return; }
        boolean here = Surveyor.here(mc), lives = !mc.player.isDeadOrDying();
        if (here && alive && !lives) MapBook.died(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
        alive = lives;
        if (mc.gui.screen() != null) return;
        if (opens) MapScreen.open();
        else if (adds && here) MapScreen.addHere(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
        else if (in != out && Minimap.on()) Minimap.zoom(in ? 1 : -1);
    }
}
