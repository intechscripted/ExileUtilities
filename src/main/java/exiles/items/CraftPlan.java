package exiles.items;

import java.util.*;

/** What is still to do for one pinned item: every craft in order, with what the player already carries. */
record CraftPlan(String target, int amount, boolean finished, int percent, List<CraftPlan.Step> steps) {
    record Part(String id, int have, int need) {
        boolean done() { return have >= need; }
    }
    /** One craft. Its result is a part of a later step, or the pinned item itself. */
    record Step(String makes, int count, ItemBook.Recipe recipe, List<Part> parts) {
        boolean ready() { return parts.stream().allMatch(Part::done); }
    }
    private static final class Work {
        int wanted, crafts;
        final Map<String, int[]> parts = new LinkedHashMap<>();
    }

    /** One plan for each pin, in order. What was carried before pinning does not count as the result. */
    static List<CraftPlan> all(List<CraftPins.Pin> pins, Map<String, Integer> counts) {
        var pool = new HashMap<>(counts);
        var result = new ArrayList<CraftPlan>();
        for (var pin : pins)
            result.add(of(pin.id(), pin.amount() - Math.max(0, counts.getOrDefault(pin.id(), 0) - pin.carried()), pool));
        return List.copyOf(result);
    }
    /** Takes what it uses out of the pool, so two pinned items never count the same material. */
    static CraftPlan of(String target, int amount, Map<String, Integer> pool) {
        if (amount <= 0) return new CraftPlan(target, 0, true, 100, List.of());
        var work = new HashMap<String, Work>();
        craft(target, amount, pool, work);
        var steps = new ArrayList<Step>();
        long missing = 0;
        for (var e : work.entrySet()) {
            var parts = new ArrayList<Part>();
            for (var p : e.getValue().parts.entrySet()) {
                parts.add(new Part(p.getKey(), p.getValue()[0], p.getValue()[1]));
                if (!ItemBook.RECIPES.containsKey(p.getKey())) missing += p.getValue()[1] - p.getValue()[0];
            }
            steps.add(new Step(e.getKey(), e.getValue().crafts * ItemBook.RECIPES.get(e.getKey()).makes(), ItemBook.RECIPES.get(e.getKey()), List.copyOf(parts)));
        }
        // An item is always made before anything that uses it.
        steps.sort(Comparator.<Step>comparingInt(s -> depth(s.makes())).thenComparing(Step::makes));
        long total = materials(target, amount);
        return new CraftPlan(target, amount, false, total == 0 ? 0 : (int) (100 * (total - missing) / total), List.copyOf(steps));
    }
    private static void craft(String id, int count, Map<String, Integer> pool, Map<String, Work> work) {
        var recipe = ItemBook.RECIPES.get(id);
        var mine = work.computeIfAbsent(id, k -> new Work());
        mine.wanted += count;
        int more = Math.ceilDiv(mine.wanted, recipe.makes()) - mine.crafts;
        mine.crafts += more;
        for (var part : recipe.from()) {
            int need = part.count() * more, have = Math.min(need, pool.getOrDefault(part.id(), 0));
            if (have > 0) pool.merge(part.id(), -have, Integer::sum);
            var line = mine.parts.computeIfAbsent(part.id(), k -> new int[2]);
            line[0] += have;
            line[1] += need;
            if (have < need && ItemBook.RECIPES.containsKey(part.id())) craft(part.id(), need - have, pool, work);
        }
    }
    /** How many basic materials it takes when starting with nothing. */
    private static long materials(String id, int count) {
        var recipe = ItemBook.RECIPES.get(id);
        if (recipe == null) return count;
        long total = 0;
        for (var part : recipe.from()) total += materials(part.id(), part.count() * Math.ceilDiv(count, recipe.makes()));
        return total;
    }
    static int depth(String id) {
        var recipe = ItemBook.RECIPES.get(id);
        return recipe == null ? 0 : 1 + recipe.from().stream().mapToInt(p -> depth(p.id())).max().orElse(0);
    }
}
