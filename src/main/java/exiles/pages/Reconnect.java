package exiles.pages;

import exiles.timers.Settings;
import exiles.timers.mixin.DisconnectReason;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Joins MineBounds again from the disconnect screen, by hand or after a wait that the player chooses. */
public final class Reconnect {
    private static final int HEIGHT = 64;
    /** The server that was joined last, or null when it was not MineBounds. */
    private static ServerData last;
    private static int tries;
    private static long due;
    private static Screen shown;
    private static boolean allowed;
    private static List<AbstractWidget> added = List.of();
    private static int textY, boxY, labelX;

    private Reconnect() {}

    /** Called whenever the game starts to connect to a server. */
    public static void connecting(ServerData server) { last = server != null && JoinButton.ours(server.ip) ? server : null; }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) return;
            tries = 0;
            var server = mc.getCurrentServer();
            if (mc.hasSingleplayerServer() || server != null && !JoinButton.ours(server.ip)) last = null;
        });
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof DisconnectedScreen) || last == null) return;
            if (screen != shown) {
                shown = screen;
                added = List.of();
                allowed = allowed(((DisconnectReason) screen).exilesDetails().reason());
                restart();
            }
            build(screen, mc, width, height);
            ScreenEvents.remove(screen).register(s -> { if (shown == s) shown = null; });
            ScreenEvents.afterTick(screen).register(s -> { if (counting() && mc.gui.overlay() == null && System.nanoTime() >= due) connect(mc); });
            ScreenEvents.afterForeground(screen).register((s, g) -> draw(mc, g, width));
        });
    }
    private static boolean allowed(Component reason) {
        var keys = new ArrayList<String>();
        keys(reason, keys);
        return RetryRule.allowed(reason.getString(), keys);
    }
    private static void keys(Component text, List<String> into) {
        if (text.getContents() instanceof TranslatableContents t) {
            into.add(t.getKey());
            for (var arg : t.getArgs()) if (arg instanceof Component c) keys(c, into);
        }
        text.getSiblings().forEach(s -> keys(s, into));
    }

    private static boolean counting() { return shown != null && last != null && allowed && Settings.active.reconnect().on(); }
    private static void restart() { due = System.nanoTime() + Settings.active.reconnect().seconds() * 1_000_000_000L; }
    private static void connect(Minecraft mc) {
        tries++;
        shown = null;
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, ServerAddress.parseString(last.ip), last, false, null);
    }
    private static void save(boolean on, int seconds) {
        var next = Settings.active.withReconnect(new Settings.Reconnect(on, seconds));
        try { next.save(); }
        catch (IOException e) {
            Settings.active = next;
            System.getLogger("ExileUtilities").log(System.Logger.Level.WARNING, "Could not save the reconnect setting", e);
        }
        restart();
    }
    private static Component label() { return Component.literal("Auto reconnect: " + (Settings.active.reconnect().on() ? "On" : "Off")); }

    /** Below the game's own buttons. Those move up when there is not enough room. */
    private static void build(Screen screen, Minecraft mc, int width, int height) {
        var widgets = Screens.getWidgets(screen);
        widgets.removeAll(added);
        int top = height, bottom = 0, x = width / 2 - 100;
        for (var w : widgets) { top = Math.min(top, w.getY()); bottom = Math.max(bottom, w.getY() + w.getHeight()); }
        int up = Math.clamp(bottom + 4 + HEIGHT - height, 0, Math.max(0, top - 4));
        for (var w : widgets) {
            w.setY(w.getY() - up);
            if (w instanceof Button) x = w.getX();
        }
        int y = Math.min(bottom - up + 4, height - HEIGHT);

        var now = Button.builder(Component.literal("Reconnect now"), b -> connect(mc)).bounds(x, y, 200, 20).build();
        boxY = y + 24;
        var auto = Button.builder(label(), b -> {
            save(!Settings.active.reconnect().on(), Settings.active.reconnect().seconds());
            b.setMessage(label());
        }).bounds(x, boxY, 116, 20).build();
        var box = new EditBox(mc.font, x + 120, boxY, 34, 20, Component.literal("Seconds before trying again"));
        box.setMaxLength(4);
        box.setValue(Integer.toString(Settings.active.reconnect().seconds()));
        box.setTooltip(Tooltip.create(Component.literal("How long to wait before trying again, from " + RetryRule.LEAST + " to " + RetryRule.MOST + " seconds")));
        box.setResponder(typed -> {
            int seconds = RetryRule.seconds(typed);
            box.setTextColor(seconds == 0 ? 0xFFFF9990 : EditBox.DEFAULT_TEXT_COLOR);
            if (seconds != 0 && seconds != Settings.active.reconnect().seconds()) save(Settings.active.reconnect().on(), seconds);
        });
        textY = boxY + 26;
        labelX = x + 158;
        added = List.of(now, auto, box);
        widgets.addAll(added);
    }
    private static void draw(Minecraft mc, GuiGraphicsExtractor g, int width) {
        g.text(mc.font, "seconds", labelX, boxY + 6, 0xFFE0E0E0, true);
        if (!Settings.active.reconnect().on()) return;
        if (!allowed) { g.centeredText(mc.font, "Not retried by itself after this message", width / 2, textY, 0xFFB4C6C7); return; }
        long left = Math.max(0, (due - System.nanoTime() + 999_999_999L) / 1_000_000_000L);
        g.centeredText(mc.font, "Trying again in " + left + (left == 1 ? " second" : " seconds") + (tries > 0 ? " · tried " + tries + (tries == 1 ? " time" : " times") : ""), width / 2, textY, 0xFFFFDA87);
    }
}
