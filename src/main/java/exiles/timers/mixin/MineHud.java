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
    private void drawExilesTimer(GuiGraphicsExtractor graphics, CallbackInfo ci) {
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
        // Reserve the potion icon and its countdown even when the booster is inactive.
        int topBaseline = cfg.corner().equals("top-left") ? 38 : 8;
        int y = cfg.corner().startsWith("bottom") ? graphics.guiHeight() - 6 - 15 * exilesRows.size() : topBaseline;
        for (var row : exilesRows) {
            int width = mc.font.width(row.text());
            int x = cfg.corner().endsWith("right") ? Math.max(6, graphics.guiWidth() - width - 8) : 8;
            graphics.fill(x - 4, y - 3, x + width + 4, y + 11, 0xB010151A);
            graphics.text(mc.font, row.text(), x, y, row.open() ? 0xFF90F1AF : 0xFFFFDA87, true);
            y += 15;
        }
    }
}
