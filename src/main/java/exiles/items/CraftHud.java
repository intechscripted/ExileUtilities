package exiles.items;

import exiles.combat.CombatHud;
import exiles.timers.MoveHudScreen;
import exiles.timers.PanelSize;
import exiles.timers.Settings;
import exiles.timers.TimerHud;
import exiles.timers.TimerPlace;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the pinned crafts: each step as material + material = result, down to the pinned item. */
public final class CraftHud {
    static final int DONE = 0xFF90F1AF, SOME = 0xFFFFDA87, NONE = 0xFFFF9990, TEXT = 0xFFE8F0F0, DIM = 0xFF9DB0B5;
    private static final int PAD = 5, NAME = 170, CLOSE = 9;

    private interface Row {
        int width(Font font);
        int height();
        void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width);
    }
    /** An icon, a name and a count at the right. */
    private record Line(String mark, String icon, String text, int color, String right, int rightColor) implements Row {
        public int width(Font font) { return 20 + font.width(text) + (right.isEmpty() ? 0 : 10 + font.width(right)); }
        public int height() { return 10; }
        public void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            g.text(font, mark, x, y + 1, DIM, true);
            ItemBook.smallIcon(g, icon, x + 9, y);
            g.text(font, text, x + 20, y + 1, color, true);
            g.text(font, right, x + width - font.width(right), y + 1, rightColor, true);
        }
    }
    private record Title(String icon, String text, String right, int color, int percent) implements Row {
        public int width(Font font) { return 20 + font.width(text) + CLOSE + 9 + font.width(right); }
        public int height() { return 22; }
        public void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width) { draw(g, font, x, y, width, 0); }
        /** Keeps some room free at the end of the line. */
        void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width, int free) {
            ItemBook.icon(g, icon, x, y);
            g.text(font, text, x + 20, y + 4, color, true);
            g.text(font, right, x + width - free - font.width(right), y + 4, percent == 100 ? DONE : SOME, true);
            g.fill(x, y + 18, x + width, y + 19, 0xFF34454D);
            g.fill(x, y + 18, x + width * percent / 100, y + 19, percent == 100 ? DONE : 0xFF66CABB);
        }
    }
    private record Gap(int height) implements Row {
        public int width(Font font) { return 0; }
        public void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width) {}
    }
    /** One step without names. The result is null when the materials continue on the next row. */
    private record Icons(List<CraftPlan.Part> parts, String result) implements Row {
        private static String count(CraftPlan.Part part) { return part.have() + "/" + part.need(); }
        public int width(Font font) {
            int width = result == null ? 0 : 28;
            for (var part : parts) width += 18 + font.width(count(part)) + 10;
            return width;
        }
        public int height() { return 18; }
        public void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width) {
            for (int i = 0; i < parts.size(); i++) {
                var part = parts.get(i);
                ItemBook.icon(g, part.id(), x, y + 1);
                g.text(font, count(part), x + 18, y + 5, color(part), true);
                x += 18 + font.width(count(part)) + 2;
                g.text(font, i + 1 == parts.size() && result != null ? "=" : "+", x, y + 5, DIM, true);
                x += 8;
            }
            if (result != null) ItemBook.icon(g, result, x + 2, y + 1);
        }
    }

    private static List<Row> cached = List.of();
    private static List<CraftPlan> cachedPlans;
    private static boolean cachedNames;
    private static int cachedHeight, cachedSize;

    private CraftHud() {}

    static int color(CraftPlan.Part part) { return part.done() ? DONE : part.have() > 0 ? SOME : NONE; }

    private static boolean visible(Minecraft mc) { return !CraftPins.all().isEmpty() && CombatHud.on(mc) && Settings.active.enabled(Settings.Feature.CRAFT_HUD); }
    /** The corner of the screen that the panel keeps its distance to. */
    public static String corner(TimerPlace place) { return place == null ? "top-left" : place.corner(); }

    public static void draw(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        if (!visible(mc) || mc.gui.screen() instanceof MoveHudScreen) return;
        if (HudMenu.CRAFTS.offer(mc)) return;
        draw(g, mc.font, panel(mc.font, CraftPins.place(), CraftPins.size(), g.guiWidth(), g.guiHeight()));
    }
    public static TimerHud.Panel panel(Font font, TimerPlace place, int chosen, int screenWidth, int screenHeight) {
        var rows = rows(font, screenHeight, chosen);
        int fullWidth = 0, fullHeight = 2 * PAD;
        for (var row : rows) { fullWidth = Math.max(fullWidth, row.width(font)); fullHeight += row.height(); }
        fullWidth += 2 * PAD;
        int size = PanelSize.fit(chosen, fullWidth, fullHeight, screenWidth, screenHeight);
        int width = PanelSize.scaled(fullWidth, size), height = PanelSize.scaled(fullHeight, size);
        if (place == null) {
            int top = Math.max(0, (screenHeight - height) / 2);
            var timers = TimerHud.last();
            if (timers != null && timers.left() < 4 + width && timers.top() < top + height && top < timers.top() + timers.height() + 6)
                top = Math.max(0, Math.min(timers.top() + timers.height() + 6, screenHeight - height));
            return new TimerHud.Panel(4, top, fullWidth, fullHeight, size);
        }
        return new TimerHud.Panel(place.left(width, screenWidth), place.top(height, screenHeight), fullWidth, fullHeight, size);
    }
    /** Draws the rows that the panel was just measured with. */
    public static void draw(GuiGraphicsExtractor g, Font font, TimerHud.Panel at) { draw(g, font, at, false, null); }
    /** With an x for every pinned craft. The one under the mouse, if any, lights up. */
    static void draw(GuiGraphicsExtractor g, Font font, TimerHud.Panel at, boolean closable, String lit) {
        at.draw(g, () -> {
            g.fill(0, 0, at.fullWidth(), at.fullHeight(), 0xB010151A);
            int y = PAD;
            for (var row : cached) {
                if (closable && row instanceof Title title) {
                    title.draw(g, font, PAD, y, at.fullWidth() - 2 * PAD, CLOSE + 4);
                    int x = at.fullWidth() - PAD - CLOSE;
                    boolean over = title.icon().equals(lit);
                    g.fill(x, y + 3, x + CLOSE, y + 3 + CLOSE, over ? 0xFFB4473F : 0xFF34454D);
                    // Drawn by hand, because the letter is not centred in so small a box.
                    for (int i = 0; i < 5; i++) {
                        g.fill(x + 2 + i, y + 5 + i, x + 3 + i, y + 6 + i, TEXT);
                        g.fill(x + 6 - i, y + 5 + i, x + 7 - i, y + 6 + i, TEXT);
                    }
                } else row.draw(g, font, PAD, y, at.fullWidth() - 2 * PAD);
                y += row.height();
            }
        });
    }

    /** The pinned item whose x is at this spot on the screen, or null. */
    static String closing(TimerHud.Panel at, double mouseX, double mouseY) {
        double x = (mouseX - at.left()) * 100 / at.size(), y = (mouseY - at.top()) * 100 / at.size();
        int left = at.fullWidth() - PAD - CLOSE, top = PAD + 3;
        for (var row : cached) {
            if (row instanceof Title title && x >= left - 2 && x < left + CLOSE + 2 && y >= top - 2 && y < top + CLOSE + 2) return title.icon();
            top += row.height();
        }
        return null;
    }

    private static List<Row> rows(Font font, int screenHeight, int size) {
        // An example, so the panel can be placed before anything is pinned.
        var plans = CraftPins.all().isEmpty() ? example() : CraftPins.plans();
        boolean names = Settings.active.enabled(Settings.Feature.CRAFT_NAMES);
        if (plans == cachedPlans && names == cachedNames && screenHeight == cachedHeight && size == cachedSize) return cached;
        cachedPlans = plans;
        cachedNames = names;
        cachedHeight = screenHeight;
        cachedSize = size;
        // Names may cover three fifths of the screen, or all of it when the player enlarged the panel.
        int most = (screenHeight - 20) * 100 / size, room = Math.min(most, screenHeight * 60 / Math.min(size, 100));
        var rows = build(font, plans, names);
        if (names && height(rows) > room) rows = build(font, plans, false);
        while (height(rows) > most) rows.removeLast();
        return cached = List.copyOf(rows);
    }
    private static List<CraftPlan> examplePlan;
    private static List<CraftPlan> example() {
        if (examplePlan == null) examplePlan = CraftPlan.all(List.of(new CraftPins.Pin("heavy_bow", 1, 0)), Map.of("raiders_metal", 1));
        return examplePlan;
    }
    private static int height(List<Row> rows) { return rows.stream().mapToInt(Row::height).sum(); }

    private static List<Row> build(Font font, List<CraftPlan> plans, boolean names) {
        var rows = new ArrayList<Row>();
        for (var plan : plans) {
            if (!rows.isEmpty()) rows.add(new Gap(6));
            var item = ItemBook.ITEMS.get(plan.target());
            rows.add(new Title(item.id(), trim(font, item.name() + (plan.amount() > 1 ? " ×" + plan.amount() : "")),
                    plan.finished() ? "Crafted" : plan.percent() + "%", item.color(), plan.percent()));
            for (int s = 0; s < plan.steps().size(); s++) {
                var step = plan.steps().get(s);
                if (names) {
                    if (s > 0) rows.add(new Gap(4));
                    for (int i = 0; i < step.parts().size(); i++) {
                        var part = step.parts().get(i);
                        rows.add(new Line(i == 0 ? "" : "+", part.id(), trim(font, ItemBook.name(part.id())), part.done() ? DIM : TEXT, part.have() + "/" + part.need(), color(part)));
                    }
                    String result = ItemBook.name(step.makes()) + (step.count() > 1 ? " ×" + step.count() : "");
                    rows.add(new Line("=", step.makes(), trim(font, result), step.ready() ? DONE : SOME, step.ready() ? "Craft now" : "", DONE));
                } else for (int i = 0; i < step.parts().size(); i += 4) {
                    int end = Math.min(i + 4, step.parts().size());
                    rows.add(new Icons(step.parts().subList(i, end), end == step.parts().size() ? step.makes() : null));
                }
            }
        }
        return rows;
    }
    private static String trim(Font font, String text) {
        return font.width(text) <= NAME ? text : font.plainSubstrByWidth(text, NAME - 6) + "…";
    }
}
