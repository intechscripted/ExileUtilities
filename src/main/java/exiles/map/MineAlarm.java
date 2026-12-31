package exiles.map;

import exiles.pages.MineBoundsWorld;
import exiles.pins.DestinationGuide;
import exiles.pins.MapSupport;
import exiles.timers.Schedule;
import exiles.timers.Settings;
import exiles.timers.TimerList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/** Makes an Elder Mine the destination a chosen time before it opens. */
public final class MineAlarm {
    /** What to do about one mine now. */
    enum Act { NOTHING, LEAD, OFFER }
    /** The opening that each mine was last announced for. */
    private static final Map<String, Long> done = new HashMap<>();
    /** The mine that this set as the destination, and when it closes. */
    private static Markers.Marker leading;
    private static long closes;
    private static int ticks;

    private MineAlarm() {}

    /** The mines that are due, the next one to open first. Each opening comes up once. */
    static List<Schedule> due(long now, int minutes, Predicate<Schedule> wanted, Map<String, Long> done) {
        if (minutes < 1) return List.of();
        return Schedule.MINES.stream().filter(wanted).filter(mine -> {
            var state = mine.at(now);
            return !state.open() && state.remaining() <= minutes * 60L && done.getOrDefault(mine.name(), 0L) != now + state.remaining();
        }).sorted(java.util.Comparator.comparingInt(mine -> mine.at(now).remaining())).toList();
    }
    /** The player's own destination is never replaced. */
    static Act act(boolean hasDestination) { return hasDestination ? Act.OFFER : Act.LEAD; }

    static void tick(Minecraft mc) {
        if (++ticks % 20 != 0 || mc.player == null || mc.level == null || !MineBoundsWorld.onServer() || MineBoundsWorld.lobby(mc.level)) return;
        long now = System.currentTimeMillis() / 1000;
        var current = DestinationGuide.current();
        if (leading != null && (current == null || current.x() != leading.x() || current.z() != leading.z())) leading = null;
        if (leading != null && now >= closes) {
            MapSupport.cancel();
            mc.player.sendSystemMessage(Component.literal(leading.name() + " has closed, so its waypoint was removed.").withColor(0xB4C6C7));
            leading = null;
            current = null;
        }
        for (var mine : due(now, MapBook.mineMinutes(), m -> Settings.active.enabled(TimerList.SWITCHES.get(Schedule.MINES.indexOf(m))), done)) {
            int remaining = mine.at(now).remaining();
            done.put(mine.name(), now + remaining);
            var marker = marker(mine.name());
            if (marker == null) continue;
            String when = mine.name() + " opens in " + (remaining < 90 ? remaining + " seconds" : Math.round(remaining / 60.0) + " minutes") + ". ";
            if (act(current != null) == Act.LEAD && MapSupport.lead(marker.name(), marker.x(), marker.y(), marker.z()).isEmpty()) {
                leading = marker;
                closes = now + remaining + mine.duration();
                current = new DestinationGuide.Target(marker.name(), marker.x(), marker.y(), marker.z(), -1);
                mc.player.sendSystemMessage(Component.literal(when).withColor(0xFFDA87).append(Component.literal("Your waypoint is set. ").withColor(0xE8F0F0)).append(link("[Cancel]", "/eu cancel", "Remove the waypoint")));
            } else mc.player.sendSystemMessage(Component.literal(when).withColor(0xFFDA87).append(link("[Set waypoint]", "/eu mine " + mine.name(), "Replaces your current destination")));
        }
    }
    private static Component link(String text, String command, String tip) {
        return Component.literal(text).withStyle(s -> s.withColor(0x66CABB).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(tip))));
    }
    private static Markers.Marker marker(String mine) { return Markers.PLACES.stream().filter(m -> m.mine() != null && m.name().equalsIgnoreCase(mine)).findFirst().orElse(null); }
    /** For the command and the link in chat. Returns what happened. */
    public static String lead(String mine) {
        var marker = marker(mine);
        if (marker == null) return "There is no Elder Mine with that name.";
        String error = MapSupport.lead(marker.name(), marker.x(), marker.y(), marker.z());
        return error.isEmpty() ? "Your waypoint leads to " + marker.name() + "." : error;
    }
}
