package exiles.items;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/** Counts the Exiles items in the player's inventory, including the one on the mouse. */
final class Carried {
    private static final long REFRESH = 150_000_000L;
    private static ItemStack[] seen = new ItemStack[0];
    private static String[] ids = new String[0];
    private static Map<String, Integer> counts = Map.of();
    private static long checked;

    private Carried() {}

    /** A new map each time something changed, so callers can compare with ==. */
    static Map<String, Integer> counts() {
        var player = Minecraft.getInstance().player;
        if (player == null) return counts = Map.of();
        long now = System.nanoTime();
        if (now - checked < REFRESH && checked != 0) return counts;
        checked = now;
        var inventory = player.getInventory();
        int size = inventory.getContainerSize();
        if (seen.length != size + 1) { seen = new ItemStack[size + 1]; ids = new String[size + 1]; }
        var found = new HashMap<String, Integer>();
        for (int i = 0; i <= size; i++) {
            var stack = i < size ? inventory.getItem(i) : player.containerMenu.getCarried();
            // Working out which item this is takes a while, so only do it for new stacks.
            if (stack != seen[i]) { seen[i] = stack; ids[i] = ItemBook.of(stack); }
            if (ids[i] != null && !stack.isEmpty()) found.merge(ids[i], stack.getCount(), Integer::sum);
        }
        if (!found.equals(counts)) counts = Map.copyOf(found);
        return counts;
    }
    static int count(String id) { return counts().getOrDefault(id, 0); }
}
