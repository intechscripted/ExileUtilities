package exiles.pins;

import net.minecraft.client.Minecraft;
import xaero.hud.minimap.BuiltInHudModules;

/** Reads where Xaero's drew the minimap. */
final class XaeroHud {
    private XaeroHud() {}

    static TimerSpot.Box minimap() {
        var module = BuiltInHudModules.MINIMAP;
        var session = module.getCurrentSession();
        if (session == null || !session.isActive()) return null;
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        var at = module.getPushState();
        return new TimerSpot.Box(at.x, at.y, at.x + session.getWidth(scale), at.y + session.getHeight(scale));
    }
}
