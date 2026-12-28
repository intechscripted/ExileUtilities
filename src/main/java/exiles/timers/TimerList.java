package exiles.timers;

import java.io.IOException;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

public final class TimerList {
    static final CustomTimers custom = new CustomTimers(FabricLoader.getInstance().getConfigDir().resolve("exileutilities-timers.properties"));
    private static boolean reported;

    public static List<Schedule.Entry> entries(long now, int warning) {
        return entries(now,warning,mine->true);
    }
    public static List<Schedule.Entry> hudEntries(long now,Settings cfg){
        return entries(now,cfg.warning(),mine->cfg.enabled(mine==Schedule.GROTTO?Settings.Feature.GROTTO:Settings.Feature.OCEANIC));
    }
    private static List<Schedule.Entry> entries(long now,int warning,java.util.function.Predicate<Schedule> enabled){
        var result = Schedule.entries(now, warning,enabled);
        try {
            for (Schedule timer : custom.all()) {
                Schedule.Entry row = timer.customEntry(now, warning);
                if (row != null) result.add(row);
            }
            reported = false;
        } catch (IOException e) {
            if (!reported) System.getLogger("ExileUtilities").log(System.Logger.Level.ERROR, "Could not read custom timers", e);
            reported = true;
        }
        result.sort(Comparator.comparing(Schedule.Entry::open).reversed().thenComparingInt(Schedule.Entry::remaining));
        return result;
    }
}
