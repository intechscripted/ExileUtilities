package exiles.items;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class CraftPlanCheck {
    private static void expect(String what, Object actual, Object wanted) {
        if (!Objects.equals(actual, wanted)) throw new AssertionError(what + ": " + actual + " differs from " + wanted);
    }
    private static CraftPlan plan(String id, int amount, Map<String, Integer> carried) { return CraftPlan.of(id, amount, new HashMap<>(carried)); }
    private static List<String> order(CraftPlan plan) { return plan.steps().stream().map(CraftPlan.Step::makes).toList(); }
    private static CraftPlan.Part part(CraftPlan plan, int step, String id) {
        return plan.steps().get(step).parts().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    public static void main(String[] args) {
        // Two materials make the steel, then the steel and two more materials make the bow.
        var fresh = plan("heavy_bow", 1, Map.of());
        expect("order", order(fresh), List.of("simple_fletching_steel", "heavy_bow"));
        expect("nothing yet", fresh.percent(), 0);
        expect("steel needed", part(fresh, 1, "simple_fletching_steel"), new CraftPlan.Part("simple_fletching_steel", 0, 1));

        // Half way, with one step ready to craft.
        var half = plan("heavy_bow", 1, Map.of("simple_crafters_steel", 1, "sinew", 5));
        expect("two of four materials", half.percent(), 50);
        expect("steel can be made", half.steps().getFirst().ready(), true);
        expect("bow cannot", half.steps().getLast().ready(), false);
        expect("only counts what it needs", part(half, 0, "sinew").have(), 1);

        // A crafted part removes its own step.
        var steel = plan("heavy_bow", 1, Map.of("simple_fletching_steel", 1));
        expect("no steel step", order(steel), List.of("heavy_bow"));
        expect("steel counts for both its materials", steel.percent(), 50);
        expect("everything ready", plan("heavy_bow", 1, Map.of("simple_fletching_steel", 1, "raiders_metal", 1, "advanced_bow_string", 1)).percent(), 100);
        expect("finished", plan("heavy_bow", 0, Map.of()).finished(), true);

        // Larger amounts multiply through the chain, less what is already crafted.
        var three = plan("heavy_bow", 3, Map.of("simple_fletching_steel", 1));
        expect("two more steels", part(three, 0, "sinew").need(), 2);
        expect("three steels in the bows", part(three, 1, "simple_fletching_steel"), new CraftPlan.Part("simple_fletching_steel", 1, 3));

        // Two pins never share a material.
        var pins = CraftPlan.all(List.of(new CraftPins.Pin("heavy_bow", 1, 0), new CraftPins.Pin("heavy_bow", 1, 0)), Map.of("raiders_metal", 1));
        expect("first gets it", part(pins.get(0), 1, "raiders_metal").have(), 1);
        expect("second does not", part(pins.get(1), 1, "raiders_metal").have(), 0);
        // A bow from before the pin is not the result. A new one is.
        var old = List.of(new CraftPins.Pin("heavy_bow", 1, 1));
        expect("old bow", CraftPlan.all(old, Map.of("heavy_bow", 1)).getFirst().finished(), false);
        expect("new bow", CraftPlan.all(old, Map.of("heavy_bow", 2)).getFirst().finished(), true);

        // Every recipe in the data: known items, no loops, and each part is made before it is used.
        for (var id : ItemBook.RECIPES.keySet()) {
            if (!ItemBook.ITEMS.containsKey(id)) throw new AssertionError("Unknown result " + id);
            var made = new HashSet<String>();
            for (var step : plan(id, 2, Map.of()).steps()) {
                for (var p : step.parts()) {
                    if (!ItemBook.ITEMS.containsKey(p.id())) throw new AssertionError("Unknown material " + p.id());
                    if (ItemBook.RECIPES.containsKey(p.id()) && !made.contains(p.id())) throw new AssertionError(p.id() + " is used before it is made for " + id);
                }
                made.add(step.makes());
            }
            expect("last step of " + id, made.contains(id), true);
        }

        // Search: names, kinds and what an item is about.
        expect("empty search", ItemBook.search("").size(), ItemBook.ITEMS.size());
        expect("name", ItemBook.search("elementalists bow").getFirst().id(), "elementalists_bow");
        expect("curly apostrophe", ItemBook.search("elementalist’s").isEmpty(), false);
        expect("kind", ItemBook.search("@ranged").stream().allMatch(i -> i.kind().equals("Ranged Weapon")), true);
        expect("craftable", ItemBook.search("@craftable").size(), ItemBook.RECIPES.size());
        expect("material", ItemBook.search("#sinew").stream().anyMatch(i -> i.id().equals("simple_fletching_steel")), true);
        expect("nothing", ItemBook.search("zzzz").isEmpty(), true);

        // The list leaves room for the panel on wide screens and hides when there is none.
        expect("too narrow", ItemBrowser.layout(320, 240, 260, List.of()), null);
        var grid = ItemBrowser.layout(960, 540, 574, List.of());
        expect("room for the panel", grid != null && ItemBrowser.layout(1280, 720, 734, List.of()) != null, true);
        // It flows around the minimap, wherever that is, and stays in reach of the mouse everywhere else.
        for (int[] size : new int[][]{{960, 540, 574}, {640, 360, 414}, {480, 270, 334}}) {
            int full = ItemBrowser.layout(size[0], size[1], size[2], List.of()).cells().size();
            for (int mx = size[2]; mx <= size[0] - 118; mx += 9) for (int my = 6; my <= size[1] - 135; my += 9) {
                var map = new ItemBrowser.Box(mx - 6, my - 6, 124, 141);
                var around = ItemBrowser.layout(size[0], size[1], size[2], List.of(map));
                if (around == null) throw new AssertionError("no list beside a map at " + mx + ", " + my + " of " + size[0]);
                var parts = new java.util.ArrayList<>(around.cells());
                parts.add(around.head());
                parts.add(around.foot());
                for (int i = 0; i < parts.size(); i++) {
                    var a = parts.get(i);
                    if (a.x() < 0 || a.y() < 0 || a.x() + a.w() > size[0] || a.y() + a.h() > size[1]) throw new AssertionError("outside the screen: " + a);
                    if (map.meets(a.x(), a.y(), a.w(), a.h())) throw new AssertionError("covers the map: " + a);
                    for (int k = i + 1; k < parts.size(); k++) if (parts.get(k).meets(a.x(), a.y(), a.w(), a.h())) throw new AssertionError("covers itself: " + a + " " + parts.get(k));
                }
                expect("the map can be dragged", around.contains(mx + 50, my + 50), false);
                expect("fewer items", around.cells().size() <= full, true);
            }
        }

        // Facing south (+z): west (-x) is to the right.
        expect("ahead", Math.round(ItemBrowser.turn(0, 10, 0)), 0L);
        expect("right", Math.round(ItemBrowser.turn(-10, 0, 0)), 90L);
        expect("behind", Math.round(ItemBrowser.turn(0, -10, 0)), 180L);
        expect("turned to face it", Math.round(ItemBrowser.turn(-10, 0, 90)), 0L);
        System.out.println("Craft plan check passed: " + ItemBook.RECIPES.size() + " recipes, " + ItemBook.ITEMS.size() + " items.");
    }
}
