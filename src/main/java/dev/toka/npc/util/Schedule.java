package dev.toka.npc.util;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A time rule: from, until, days, times and zone. Every condition that is given must hold; one that is left out does not limit.
 * Real time, to the minute. This class uses the JDK only, so another plugin can carry the same file.
 */
public final class Schedule {
    public static final Set<String> FIELDS = Set.of("from", "until", "days", "times", "zone");
    public static final Schedule ALWAYS = new Schedule(null, null, EnumSet.allOf(DayOfWeek.class), List.of(), ZoneId.of("UTC"), Map.of());
    private static final List<String> DAYS = List.of("mon", "tue", "wed", "thu", "fri", "sat", "sun");
    private static final Pattern SPAN = Pattern.compile("([01]\\d|2[0-3]):([0-5]\\d)-(?:([01]\\d|2[0-3]):([0-5]\\d)|24:00)");
    private static final int DAY = 24 * 60;

    /** Minutes of the day; the start is included, the end is not. An end before the start lies on the next day. */
    record Span(int start, int end) {
        boolean overnight() { return end < start; }

        private boolean covers(int minute) {
            return overnight() ? minute >= start || minute < end : minute >= start && minute < end;
        }
    }

    private final Instant from, until;
    private final Set<DayOfWeek> days;
    private final List<Span> times;
    private final ZoneId zone;
    private final Map<String, Object> source;

    private Schedule(Instant from, Instant until, Set<DayOfWeek> days, List<Span> times, ZoneId zone, Map<String, Object> source) {
        this.from = from;
        this.until = until;
        this.days = days;
        this.times = times;
        this.zone = zone;
        this.source = source;
    }

    /**
     * @param value    the mapping of the file; null or empty means always
     * @param fallback the zone when the rule names none
     * @throws IllegalArgumentException for an unknown field, a wrong value, an empty period or overlapping times
     */
    public static Schedule parse(Object value, ZoneId fallback) {
        if (value == null) return ALWAYS;
        if (!(value instanceof Map<?, ?> data)) throw new IllegalArgumentException("when");
        if (data.isEmpty()) return ALWAYS;
        var source = new LinkedHashMap<String, Object>();
        data.forEach((key, item) -> {
            if (!FIELDS.contains(String.valueOf(key))) throw new IllegalArgumentException(String.valueOf(key));
            source.put(String.valueOf(key), item);
        });
        ZoneId zone = fallback;
        if (source.get("zone") != null) try {
            zone = ZoneId.of(String.valueOf(source.get("zone")));
        } catch (java.time.DateTimeException unknown) {
            throw new IllegalArgumentException("zone: " + source.get("zone"));
        }
        Instant from = instant(source.get("from"), zone), until = instant(source.get("until"), zone);
        if (from != null && until != null && !from.isBefore(until)) throw new IllegalArgumentException("from >= until");
        return new Schedule(from, until, days(source.get("days")), times(source.get("times")), zone, Collections.unmodifiableMap(source));
    }

    /** A time with an offset, or a date with or without a time in the zone of the rule. */
    private static Instant instant(Object value, ZoneId zone) {
        if (value == null) return null;
        if (value instanceof Date date) return date.toInstant();
        String text = String.valueOf(value);
        try {
            if (!text.contains("T")) return LocalDate.parse(text).atStartOfDay(zone).toInstant();
            try {
                return OffsetDateTime.parse(text).toInstant();
            } catch (DateTimeParseException noOffset) {
                return LocalDateTime.parse(text).atZone(zone).toInstant();
            }
        } catch (DateTimeParseException wrong) {
            throw new IllegalArgumentException(text);
        }
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> many ? many : List.of(value);
    }

    private static Set<DayOfWeek> days(Object value) {
        if (value == null) return EnumSet.allOf(DayOfWeek.class);
        var out = EnumSet.noneOf(DayOfWeek.class);
        for (Object item : list(value)) {
            int index = DAYS.indexOf(String.valueOf(item).toLowerCase(Locale.ROOT));
            if (index < 0) throw new IllegalArgumentException("days: " + item);
            out.add(DayOfWeek.of(index + 1));
        }
        if (out.isEmpty()) throw new IllegalArgumentException("days");
        return out;
    }

    private static List<Span> times(Object value) {
        if (value == null) return List.of();
        var out = new ArrayList<Span>();
        for (Object item : list(value)) {
            var match = SPAN.matcher(String.valueOf(item));
            if (!match.matches()) throw new IllegalArgumentException("times: " + item);
            int start = Integer.parseInt(match.group(1)) * 60 + Integer.parseInt(match.group(2));
            int end = match.group(3) == null ? DAY : Integer.parseInt(match.group(3)) * 60 + Integer.parseInt(match.group(4));
            if (start == end) throw new IllegalArgumentException("times: " + item);
            var span = new Span(start, end);
            // Two spans on a circle of one day overlap exactly when one holds the start of the other.
            for (Span other : out)
                if (other.covers(span.start()) || span.covers(other.start())) throw new IllegalArgumentException("times: " + item);
            out.add(span);
        }
        if (out.isEmpty()) throw new IllegalArgumentException("times");
        return List.copyOf(out);
    }

    public boolean matches(Instant now) {
        if (from != null && now.isBefore(from) || until != null && !now.isBefore(until)) return false;
        ZonedDateTime local = now.atZone(zone);
        DayOfWeek today = local.getDayOfWeek();
        if (times.isEmpty()) return days.contains(today);
        int minute = local.getHour() * 60 + local.getMinute();
        for (Span span : times) {
            if (!span.covers(minute)) continue;
            // After midnight the span still belongs to the day it started on.
            if (days.contains(span.overnight() && minute < span.end() ? today.minus(1) : today)) return true;
        }
        return false;
    }

    /** What was written in the file, to be written back unchanged. */
    public Map<String, Object> source() { return source; }
}
