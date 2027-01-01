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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** The keys of the map, and what it notices while the player plays. */
public final class MapKeys {
    private static KeyMapping open, closer, wider, add, pin;
    private static boolean alive = true, playing;

    private MapKeys() {}

    public static void register(KeyMapping.Category category) {
        var loader = FabricLoader.getInstance();
        // Other map mods already use M and B.
        boolean maps = loader.isModLoaded("xaeroworldmap") || loader.isModLoaded("charted"), pins = maps || loader.isModLoaded("xaerominimap");
        open = key("fullmap", maps ? InputConstants.KEY_N : InputConstants.KEY_M, category);
        // Without a key of its own there, B still works: see the other mod's form below.
        add = key("addwaypoint", pins ? InputConstants.UNKNOWN.getValue() : InputConstants.KEY_B, category);
        pin = key("quickpin", InputConstants.KEY_K, category);
        closer = key("zoomin", InputConstants.KEY_RBRACKET, category);
        wider = key("zoomout", InputConstants.KEY_LBRACKET, category);
        ClientTickEvents.END_CLIENT_TICK.register(MapKeys::tick);
    }
    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities." + name, code, category));
    }
    /** M opens our map as well while it stands in for the map of another mod. */
    static boolean closes(KeyEvent event) { return open.matches(event) || MapSupport.worldMap() && event.key() == InputConstants.KEY_M; }
    static boolean adds(KeyEvent event) { return !add.isUnbound() && add.matches(event); }
    static boolean pins(KeyEvent event) { return !pin.isUnbound() && pin.matches(event); }
    /** Such as "M", for the settings. */
    public static String openName() { return open.isUnbound() ? "no key" : open.getTranslatedKeyMessage().getString(); }

    /** The full maps of the mods we support. */
    private static boolean theirs(Object screen) {
        return screen != null && (screen.getClass().getName().equals("xaero.map.gui.GuiMap") || screen.getClass().getName().equals("com.charted.client.map.WorldMapScreen"));
    }

    /** Their forms for a new waypoint. */
    private static boolean theirForm(Object screen) {
        return screen != null && (screen.getClass().getName().equals("xaero.common.gui.GuiAddWaypoint") || screen.getClass().getName().equals("com.charted.client.waypoint.WaypointEditScreen"));
    }

    private static void tick(Minecraft mc) {
        boolean opens = open.consumeClick(), adds = add.consumeClick(), pins = pin.consumeClick(), in = closer.consumeClick(), out = wider.consumeClick();
        boolean played = playing;
        playing = mc.gui.screen() == null;
        MineAlarm.tick(mc);
        if (mc.player == null) return;
        if (!MapSupport.own()) {
            if (mc.gui.screen() != null) return;
            if (opens) MapSupport.openMap();
            else if ((adds || pins) && MineBoundsWorld.onServer()) pinHere(mc);
            return;
        }
        if (MineBoundsWorld.onServer() && theirs(mc.gui.screen())) { mc.gui.setScreen(new MapScreen()); return; }
        // What is saved in their form would end up on a map that is hidden now.
        if (played && Surveyor.here(mc) && theirForm(mc.gui.screen())) { addHere(mc); return; }
        boolean here = Surveyor.here(mc), lives = !mc.player.isDeadOrDying();
        if (here && alive && !lives) MapBook.died(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
        alive = lives;
        if (mc.gui.screen() != null) return;
        if (opens) MapScreen.open();
        else if ((adds || pins) && !here) { if (MineBoundsWorld.onServer()) mc.player.sendOverlayMessage(Component.literal(ELSEWHERE)); }
        else if (adds) addHere(mc);
        else if (pins) pinHere(mc);
        else if (in != out && Minimap.on()) Minimap.zoom(in ? 1 : -1);
    }
    private static final String ELSEWHERE = "Waypoints only work in the main world, not here.";
    private static void addHere(Minecraft mc) { MapScreen.addHere(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()); }
    /** Saves a waypoint where the player stands, without opening anything. */
    private static void pinHere(Minecraft mc) {
        String problem = !Surveyor.mainWorld(mc) ? ELSEWHERE : MapSupport.own() || MapSupport.others() ? "" : "Turn on the map in /eu settings.", name = MapBook.nextPin();
        if (problem.isEmpty()) {
            int x = mc.player.getBlockX(), y = mc.player.getBlockY(), z = mc.player.getBlockZ();
            if (MapSupport.own()) problem = MapBook.pin(name, x, y, z);
            else {
                String said = MapSupport.chat(name, x, y, z, MapBook.PIN_COLOR, true);
                if (!said.startsWith("Saved ")) problem = said;
            }
        }
        mc.player.sendOverlayMessage(Component.literal(problem.isEmpty() ? "Saved " + name + " here." : problem).withColor(problem.isEmpty() ? 0x90F1AF : 0xFF9990));
        if (problem.isEmpty()) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
    }
}
