package exiles.timers;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;

final class CustomTimers {
    private static final Pattern DURATION = Pattern.compile("(\\d+)([dhms])");
    static final ZoneId UK = ZoneId.of("Europe/London");
    private final Path file;
    private Map<String, Schedule> timers;

    CustomTimers(Path file) { this.file = file; }

    Collection<Schedule> all() throws IOException {
        if (timers == null) {
            Map<String, Schedule> loaded = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            if (Files.exists(file)) {
                Properties data = new Properties();
                try (Reader in = Files.newBufferedReader(file)) {
                    data.load(in);
                    for (String name : data.stringPropertyNames()) {
                        String[] fields = data.getProperty(name).split(" ");
                        var timer = new Schedule(name, Long.parseLong(fields[0]), Integer.parseInt(fields[1]), Integer.parseInt(fields[2]));
                        if (timer.cycle() < 0 || timer.duration() < 0 || timer.duration() > timer.cycle())
                            throw new IllegalArgumentException("invalid cycle");
                        // Older one-off records stored only their due time. Preserve it as a daily anchor.
                        if (timer.cycle() == 0) timer = new Schedule(name, timer.anchor(), 86400, 0);
                        loaded.put(name, timer);
                    }
                } catch (RuntimeException e) { throw new IOException("Invalid custom timer file", e); }
            }
            timers = loaded;
        }
        return List.copyOf(timers.values());
    }

    void add(String name, String options, Instant now) throws IOException {
        all();
        if (name.isBlank() || name.length() > 48 || name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Use a name of 1 to 48 printable characters.");
        if (Schedule.builtIn(name) || timers.containsKey(name))
            throw new IllegalArgumentException("That timer already exists.");
        String[] parts = options.trim().split("\\s+");
        if (parts.length != 1 && parts.length != 3)
            throw new IllegalArgumentException("Use <time> or <time> <repeat interval> <open duration>.");
        int defaultCycle = 86400;
        long start;
        if (parts[0].matches("[0-9]{1,2}:[0-9]{2}")) {
            String[] hm = parts[0].split(":");
            LocalTime clock;
            try { clock = LocalTime.of(Integer.parseInt(hm[0]), Integer.parseInt(hm[1])); }
            catch (DateTimeException e) { throw new IllegalArgumentException("Use UK time in 24-hour H:MM format."); }
            var date = now.atZone(UK).toLocalDate();
            var target = date.atTime(clock).atZone(UK);
            if (target.toInstant().isBefore(now)) target = date.plusDays(1).atTime(clock).atZone(UK);
            start = target.toEpochSecond();
        } else {
            defaultCycle = seconds(parts[0]);
            start = now.getEpochSecond() + defaultCycle;
        }
        int cycle = parts.length == 3 ? seconds(parts[1]) : defaultCycle;
        int duration = parts.length == 3 ? seconds(parts[2]) : 0;
        if (cycle > 0 && duration >= cycle) throw new IllegalArgumentException("Open duration must be shorter than the repeat interval.");
        Map<String, Schedule> next = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        next.putAll(timers);
        next.put(name, new Schedule(name, start, cycle, duration));
        commit(next);
    }

    private static int seconds(String input) {
        Matcher m = DURATION.matcher(input.toLowerCase(Locale.ROOT));
        int end = 0;
        long total = 0;
        while (m.find() && m.start() == end) {
            end = m.end();
            int multiplier = switch (m.group(2)) { case "d" -> 86400; case "h" -> 3600; case "m" -> 60; default -> 1; };
            if (m.group(1).length() > 9) throw new IllegalArgumentException("Duration too large.");
            total += Long.parseLong(m.group(1)) * multiplier;
        }
        if (end != input.length() || total < 1 || total > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Use a positive duration like 45m, 2h30m or 30s.");
        return (int)total;
    }

    void remove(String name) throws IOException {
        all();
        Map<String, Schedule> next = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        next.putAll(timers);
        if (next.remove(name) == null) throw new IllegalArgumentException("No custom timer with that name.");
        commit(next);
    }

    private void commit(Map<String, Schedule> next) throws IOException {
        Properties props = new Properties();
        next.forEach((name, s) -> props.setProperty(name, s.anchor()+" "+s.cycle()+" "+s.duration()));
        Path tmp = Files.createTempFile(file.getParent(), "eu-timers-", ".tmp");
        try {
            try (Writer out = Files.newBufferedWriter(tmp)) { props.store(out, "ExileUtilities custom timers"); }
            try { Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
            timers = next;
        } finally { Files.deleteIfExists(tmp); }
    }
}

