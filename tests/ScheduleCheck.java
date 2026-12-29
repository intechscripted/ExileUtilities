package exiles.timers;

import java.time.Instant;
import java.util.Map;

public final class ScheduleCheck {
    public static void main(String[] args) {
        // Countdowns that the game itself showed at one moment on 29 December 2026.
        long now = Instant.parse("2026-12-29T12:21:12Z").getEpochSecond();
        var game = Map.of("Lakeside Grotto", "0:38:48", "Depths of Despair", "1:38:48", "Oceanic Cavern", "1:53:48",
                "Lair of Anubis", "3:08:48", "Magma Chamber", "4:23:48", "Warden's Sanctum", "6:08:48");
        if (Schedule.MINES.size() != game.size()) throw new AssertionError("Wrong number of mines");
        for (var mine : Schedule.MINES) {
            var state = mine.at(now);
            if (state.open() || !state.countdown().equals(game.get(mine.name()))) throw new AssertionError(mine.name() + " shows " + state);
            // Every mine stays open for exactly 30 minutes.
            long opens = now + state.remaining();
            if (mine.at(opens - 1).open() || !mine.at(opens).open() || !mine.at(opens + 1799).open() || mine.at(opens + 1800).open())
                throw new AssertionError(mine.name() + " opens or closes at the wrong time");
        }
        // The nearest comes first, and nothing shows outside the warning time.
        var rows = Schedule.entries(now, -1);
        if (rows.size() != 6 || !rows.getFirst().text().startsWith("Lakeside Grotto opens in 0:38:48")) throw new AssertionError("Wrong order " + rows);
        if (!Schedule.entries(now, 30).isEmpty() || Schedule.entries(now, 120).size() != 3) throw new AssertionError("Wrong warning time");
        System.out.println("Schedule check passed.");
    }
}
