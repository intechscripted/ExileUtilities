package exiles.pages;

import exiles.timers.Settings;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** A short note at the top right that says what was sold. */
final class SaleToast implements Toast {
    private static final int MOST = 3;
    private final ItemStack icon;
    private final String title, text;
    private final int width;
    private Visibility wanted = Visibility.SHOW;

    private SaleToast(ItemStack icon, String title, String text) {
        this.icon = icon;
        this.title = title;
        this.text = text;
        var font = Minecraft.getInstance().font;
        width = Math.clamp(Math.max(font.width(title), font.width(text)) + 36, DEFAULT_WIDTH, 260);
    }

    /** One note for each sale, or a single one when there are many. */
    static void show(List<AuctionHistory.Trade> sold) {
        if (sold.isEmpty() || !Settings.active.enabled(Settings.Feature.SALE_NOTICE)) return;
        var mc = Minecraft.getInstance();
        var toasts = mc.gui.toastManager();
        if (sold.size() > MOST) {
            long all = sold.stream().mapToLong(AuctionHistory.Trade::price).sum();
            toasts.addToast(new SaleToast(sold.getFirst().stack(), sold.size() + " items sold", gems(all)));
        } else for (var t : sold) toasts.addToast(new SaleToast(t.stack(), "Sold: " + t.title() + (t.unsure() ? "?" : ""), gems(t.price())));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1, 0.5f));
    }
    private static String gems(long price) { return String.format(Locale.ROOT, "for %,d gems", price); }

    @Override public Visibility getWantedVisibility() { return wanted; }
    @Override public void update(ToastManager manager, long shown) { wanted = shown >= 6000 * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW; }
    @Override public int width() { return width; }
    @Override public void extractRenderState(GuiGraphicsExtractor g, Font font, long shown) {
        int w = width, h = height();
        g.fill(1, 0, w - 1, h, 0xFFA2654C);
        g.fill(0, 1, w, h - 1, 0xFFA2654C);
        g.fill(1, 1, w - 1, h - 1, 0xFFEAD7A1);
        g.fill(1, 1, 3, h - 1, 0xFF709747);
        if (!icon.isEmpty()) g.item(icon, 8, 8);
        g.text(font, font.plainSubstrByWidth(title, w - 34), 30, 7, 0xFF4A2A1A, false);
        g.text(font, text, 30, 18, 0xFFA42BBF, false);
    }
}
