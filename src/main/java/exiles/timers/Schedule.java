package exiles.timers;

import java.time.Instant;
import java.util.Locale;

public record Schedule(String name, long anchor, int cycle, int duration) {
    /** The Elder Mines, with the opening times that the official world map uses. */
    public static final java.util.List<Schedule> MINES = java.util.List.of(
            elder("Lakeside Grotto", "00:00", 5), elder("Oceanic Cavern", "01:15", 5),
            elder("Lair of Anubis", "02:30", 5), elder("Magma Chamber", "03:45", 5),
            elder("Warden's Sanctum", "00:30", 9), elder("Depths of Despair", "05:00", 9));

    private static Schedule elder(String name, String start, int hours) {
        return new Schedule(name, Instant.parse("2026-04-15T" + start + ":00Z").getEpochSecond(), hours * 3600, 30 * 60);
    }
    static boolean builtIn(String name) { return MINES.stream().anyMatch(mine -> mine.name().equalsIgnoreCase(name)); }

    public record Entry(String text, boolean open, int remaining) {}

    public static java.util.List<Entry> entries(long now, int warning) {
        return entries(now,warning,mine->true);
    }
    static java.util.List<Entry> entries(long now,int warning,java.util.function.Predicate<Schedule> enabled){
        var result = new java.util.ArrayList<Entry>();
        for (Schedule mine : MINES) {
            if(!enabled.test(mine))continue;
            State state = mine.at(now);
            if (state.visible(warning)) {
                result.add(new Entry(mine.name() + (state.open() ? " closes in " : " opens in ")
                        + state.countdown(), state.open(), state.remaining()));
            }
        }
        result.sort(java.util.Comparator.comparing(Entry::open).reversed().thenComparingInt(Entry::remaining));
        return result;
    }

    public record State(boolean open, int remaining) {
        public boolean visible(int warningMinutes) {
            return open || warningMinutes == -1 || remaining <= warningMinutes * 60L;
        }
        public String countdown() {
            return String.format(Locale.ROOT, "%d:%02d:%02d", remaining / 3600,
                    remaining / 60 % 60, remaining % 60);
        }
    }

    Entry customEntry(long now, int warning) {
        if (now < anchor) {
            var state = new State(false, (int)Math.min(Integer.MAX_VALUE, anchor - now));
            if (!state.visible(warning)) return null;
            return new Entry(name + (duration == 0 ? " in " : " opens in ") + state.countdown(), false, state.remaining());
        }

        var state = at(now);
        if (!state.visible(warning)) return null;
        return new Entry(name + (duration == 0 ? " in " : state.open() ? " closes in " : " opens in ") + state.countdown(), state.open(), state.remaining());
    }

    public State at(long epochSecond) {
        int phase = Math.floorMod(epochSecond - anchor, cycle);
        return phase < duration ? new State(true, duration - phase) : new State(false, cycle - phase);
    }
}


