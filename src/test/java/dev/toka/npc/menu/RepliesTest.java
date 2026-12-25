package dev.toka.npc.menu;

import dev.toka.i18n.Messages;
import dev.toka.npc.action.ActionRegistry.Result;
import dev.toka.npc.util.Texts;
import org.junit.Test;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class RepliesTest {
    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private final Texts texts = new Texts(new Messages(getClass().getClassLoader(), Path.of("target/none"), "zh-TW", warning -> fail(warning)));
    private final Replies replies = new Replies(texts, () -> TAIPEI, Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), TAIPEI));

    private String said(Map<String, List<String>> written, String code, Map<String, String> data) { return replies.line(written, new Result(code, data), "Ann"); }

    @Test public void theNextTimeIsWrittenAsPeopleSayIt() {
        var written = Map.of("used", List.of("{next}"));
        assertEquals("明天 00:00", said(written, "used", Map.of("next", "2026-12-25T16:00:00Z")));
        assertEquals("今天 22:30", said(written, "used", Map.of("next", "2026-12-25T14:30:00Z")));
        assertEquals("12 月 31 日 08:00", said(written, "used", Map.of("next", "2026-12-31T00:00:00Z")));
        assertEquals("2027 年 1 月 1 日 08:00", said(written, "used", Map.of("next", "2027-01-01T00:00:00Z")));
        assertEquals("after the feast", said(written, "used", Map.of("next", "after the feast")));
    }

    /** The midnight of an action in another zone is still said at the right moment for the players here. */
    @Test public void anotherZoneOfTheActionIsConverted() {
        for (var said : Map.of("UTC", "明天 08:00", "Asia/Tokyo", "今天 23:00", "Asia/Taipei", "明天 00:00").entrySet()) {
            var zone = ZoneId.of(said.getKey());
            var midnight = Instant.parse("2026-12-25T12:00:00Z").atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant();
            assertEquals(said.getValue(), said(Map.of("used", List.of("{next}")), "used", Map.of("next", midnight.toString())));
        }
    }

    @Test public void aLineWithAGapIsNeverSaid() {
        var written = Map.of("done", List.of("{amount} {item}", "Bye {player}"));
        for (int i = 0; i < 20; i++) assertEquals("Bye Ann", said(written, "done", Map.of("amount", "4")));
        assertEquals("$1 {x}", said(Map.of("done", List.of("{item}")), "done", Map.of("item", "$1 {x}")));
        assertEquals("這是 麵包 ×4，請收好。", said(Map.of("done", List.of("{item}")), "done", Map.of("items", "麵包 ×4")));
    }

    @Test public void everyResultHasAUsualLine() {
        assertEquals("", said(Map.of(), "done", Map.of()));
        assertTrue(said(Map.of(), "used", Map.of("next", "2026-12-25T16:00:00Z")).contains("明天 00:00"));
        for (String code : List.of("used", "full", "partial", "kept", "review", "unmet", "closed", "failed", "sold-out")) {
            String line = said(Map.of(), code, Map.of());
            assertFalse(code, line.isBlank() || line.contains("{"));
        }
        assertEquals(said(Map.of(), "failed", Map.of()), said(Map.of(), "sold-out", Map.of()));
    }
}
