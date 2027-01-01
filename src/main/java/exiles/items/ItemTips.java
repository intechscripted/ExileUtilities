package exiles.items;

import exiles.combat.CombatHud;
import exiles.combat.LootDisplay;
import exiles.combat.TipVisibility;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The sections that the mod adds to item tooltips. Each has its own shown, toggled or hidden setting. */
public final class ItemTips {
    private static final int TITLE = 0x86DACE, DONE = 0x90F1AF, SOME = 0xFFDA87, NONE = 0xFF9990, TEXT = 0xE0E5E8;
    private static final int USES_SHOWN = 24;

    private ItemTips() {}

    public static List<Component> lines(ItemStack stack) {
        var mc = Minecraft.getInstance();
        if (mc == null || !CombatHud.on(mc)) return List.of();
        var lines = new ArrayList<Component>();
        boolean recipe = TipVisibility.RECIPE.visible(mc), needed = TipVisibility.NEEDED.visible(mc);
        if (recipe || needed) {
            String id = ItemBook.of(stack);
            if (id != null) craftLines(id, recipe, needed, mc, lines);
        }
        lines.addAll(LootDisplay.sources(stack));
        var paid = exiles.pages.AuctionHistory.paid(stack);
        if (!paid.isEmpty() && !lines.isEmpty()) lines.addFirst(Component.literal("\u00a0"));
        lines.addAll(0, paid);
        return lines;
    }

    static void craftLines(String id, boolean recipe, boolean needed, Minecraft mc, List<Component> lines) {
        var made = ItemBook.RECIPES.get(id);
        if (recipe && made != null) {
            lines.add(Component.literal(made.table() ? "Runed crafting recipe" : made.title()).withColor(TITLE));
            for (var part : made.from()) {
                int have = Carried.count(part.id());
                lines.add(Component.literal(have + " / " + part.count() + "  ").withColor(have >= part.count() ? DONE : have > 0 ? SOME : NONE)
                        .append(Component.literal(ItemBook.name(part.id())).withColor(TEXT)));
            }
            if (made.gems() > 0) lines.add(Component.literal(String.format(java.util.Locale.ROOT, "%,d gems", made.gems())).withColor(SOME));
            lines.add(Component.literal("\u00a0"));
        }
        var uses = ItemBook.USES.getOrDefault(id, List.of());
        if (needed && !uses.isEmpty()) {
            var shown = uses.subList(0, Math.min(uses.size(), USES_SHOWN));
            int width = Math.clamp(mc.getWindow().getGuiScaledWidth() - 32, 64, 430);
            var section = new ArrayList<>(LootDisplay.columns("Needed for " + uses.size() + (uses.size() == 1 ? " recipe" : " recipes"),
                    shown.stream().map(ItemBook::name).toList(), shown.stream().map(u -> ItemBook.ITEMS.get(u).color()).toList(), width, mc.font::width));
            if (shown.size() < uses.size())
                section.add(section.size() - 1, Component.literal("and " + (uses.size() - shown.size()) + " more in the item list").withColor(0x9DB0B5));
            lines.addAll(section);
        }
    }
}
