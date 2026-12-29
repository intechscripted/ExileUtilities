package exiles.pages;

import exiles.timers.Settings;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** A normal Minecraft button on the title screen that joins the server. It only joins when it is pressed. */
public final class JoinButton {
    private static final String ADDRESS = "play.minebounds.com";

    private JoinButton() {}

    static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof TitleScreen) || !Settings.active.enabled(Settings.Feature.JOIN_BUTTON)) return;
            var single = find(screen, "menu.singleplayer");
            // Another mod changed the menu, or this is the demo.
            if (single == null) return;
            var button = Button.builder(Component.literal("Join MineBounds Exiles"), b -> join(screen, mc))
                    .bounds(single.getX(), single.getY() - 24, single.getWidth(), 20)
                    .tooltip(Tooltip.create(Component.literal(ADDRESS))).build();
            var multiplayer = find(screen, "menu.multiplayer");
            button.active = multiplayer == null || multiplayer.active;
            Screens.getWidgets(screen).add(button);
        });
    }
    private static AbstractWidget find(Screen screen, String key) {
        for (var widget : Screens.getWidgets(screen))
            if (widget.getMessage().getContents() instanceof TranslatableContents text && text.getKey().equals(key)) return widget;
        return null;
    }
    static boolean ours(String ip) { return ip != null && ip.split(":", 2)[0].strip().equalsIgnoreCase(ADDRESS); }
    /** Straight to the server. The game's multiplayer warning would lead to the server list instead. */
    private static void join(Screen screen, Minecraft mc) {
        var server = server(mc);
        ConnectScreen.startConnecting(screen, mc, ServerAddress.parseString(server.ip), server, false, null);
    }
    /** The player's own entry when there is one, so its resource pack choice is kept. */
    private static ServerData server(Minecraft mc) {
        var list = new ServerList(mc);
        list.load();
        for (int i = 0; i < list.size(); i++) if (ours(list.get(i).ip)) return list.get(i);
        var known = list.get(ADDRESS);
        if (known != null) return known;
        // Remembered the way Direct Connection does it, without adding it to the visible list.
        var server = new ServerData("MineBounds Exiles", ADDRESS, ServerData.Type.OTHER);
        list.add(server, true);
        list.save();
        return server;
    }
}
