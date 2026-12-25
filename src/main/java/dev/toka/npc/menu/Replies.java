package dev.toka.npc.menu;

import dev.toka.npc.action.ActionRegistry.Result;
import dev.toka.npc.util.Texts;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what a role says for a result. A line counts only when all its placeholders have a value, so a line never shows a gap;
 * the pack goes first, then the language file, which lists its lines from the most to the least telling.
 */
final class Replies {
    /** A moment in this value is written the way people say it: tomorrow 00:00. */
    private static final String NEXT = "next";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z][a-z0-9_-]*)}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Map<String, String> DEFAULTS = Map.of("done", "reply.done", "used", "reply.used", "full", "reply.full",
            "partial", "reply.partial", "kept", "reply.kept", "review", "reply.review", "unmet", "reply.unmet", "closed", "reply.closed",
            "failed", "reply.failed");

    private final Texts texts;
    private final Supplier<ZoneId> zone;
    private final Clock clock;

    Replies(Texts texts, Supplier<ZoneId> zone, Clock clock) {
        this.texts = texts;
        this.zone = zone;
        this.clock = clock;
    }

    /** @return the line, or empty when there is nothing to add to a success */
    String line(Map<String, List<String>> written, Result result, String player) {
        var values = new LinkedHashMap<>(result.data());
        values.put("player", player);
        values.computeIfPresent(NEXT, (key, value) -> moment(value));
        var own = filled(written.getOrDefault(result.code(), List.of()), values);
        if (!own.isEmpty()) return own.get(ThreadLocalRandom.current().nextInt(own.size()));
        var usual = filled(texts.lines(DEFAULTS.getOrDefault(result.code(), "reply.failed")), values);
        return usual.isEmpty() ? "" : usual.getFirst();
    }

    private static List<String> filled(List<String> lines, Map<String, String> values) {
        return lines.stream().filter(line -> PLACEHOLDER.matcher(line).results().allMatch(match -> values.containsKey(match.group(1))))
                .map(line -> PLACEHOLDER.matcher(line).replaceAll(match -> Matcher.quoteReplacement(values.get(match.group(1))))).toList();
    }

    private String moment(String value) {
        ZonedDateTime at;
        try {
            at = Instant.parse(value).atZone(zone.get());
        } catch (DateTimeParseException text) {
            return value; // the action wrote it out itself
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone.get());
        String time = TIME.format(at);
        if (at.toLocalDate().equals(today)) return texts.text("time.today", time);
        if (at.toLocalDate().equals(today.plusDays(1))) return texts.text("time.tomorrow", time);
        return texts.text(at.getYear() == today.getYear() ? "time.date" : "time.year", time, at.getMonthValue(), at.getDayOfMonth(), at.getYear());
    }
}
