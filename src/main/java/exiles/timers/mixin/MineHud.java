package exiles.timers.mixin;

import exiles.timers.*;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class MineHud {
    @Unique private long exilesSecond = Long.MIN_VALUE;
    @Unique private Settings exilesConfig;
    @Unique private java.util.List<Schedule.Entry> exilesRows = java.util.List.of();

    @Inject(method="extractHotbarAndDecorations", at=@At("TAIL"))
    private void drawExilesMap(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        exiles.map.Minimap.draw(graphics);
    }

    @Inject(method="extractHotbarAndDecorations", at=@At("TAIL"))
    private void drawExilesGuide(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        exiles.pins.DestinationGuide.hud(graphics);
    }

    @Inject(method="extractHotbarAndDecorations", at=@At("TAIL"))
    private void drawExilesCrafts(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        exiles.items.CraftHud.draw(graphics);
    }

    @Inject(method="extractHotbarAndDecorations", at=@At("TAIL"))
    private void drawExilesTimer(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        TimerHud.nextFrame();
        var mc = Minecraft.getInstance();
        var server = mc.getCurrentServer();
        if (server == null || mc.level == null) return;
        String address = server.ip.toLowerCase(Locale.ROOT);
        if (!(address.equals("play.minebounds.com") || address.startsWith("play.minebounds.com:"))) return;

        long now = System.currentTimeMillis() / 1000;
        Settings cfg = Settings.active;
        if(!cfg.enabled(Settings.Feature.HUD))return;
        if (now != exilesSecond || cfg != exilesConfig) {
            exilesSecond = now;
            exilesConfig = cfg;
            exilesRows = TimerList.hudEntries(now,cfg);
        }
        TimerHud.draw(graphics, exilesRows, cfg);
    }
}
