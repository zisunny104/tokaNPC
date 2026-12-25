package dev.toka.npc.util;

import org.junit.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class ScheduleTest {
    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    private static Schedule rule(String yaml) { return Schedule.parse(YamlCodec.read(yaml), TAIPEI); }

    /** 2026-12-25 is a Friday. */
    private static Instant at(String local) { return OffsetDateTime.parse(local + ":00+08:00").toInstant(); }

    private static void refused(String yaml) {
        assertThrows(yaml, IllegalArgumentException.class, () -> rule(yaml));
    }

    @Test public void nothingWrittenMeansAlways() {
        assertTrue(Schedule.parse(null, TAIPEI).matches(Instant.EPOCH));
        assertTrue(Schedule.parse(Map.of(), TAIPEI).matches(Instant.now()));
    }

    @Test public void theStartIsIncludedAndTheEndIsNot() {
        var rule = rule("{from: '2026-12-24T00:00:00+08:00', until: '2026-12-27T00:00:00+08:00'}");
        assertFalse(rule.matches(at("2026-12-24T00:00").minusMillis(1)));
        assertTrue(rule.matches(at("2026-12-24T00:00")));
        assertTrue(rule.matches(at("2026-12-27T00:00").minusMillis(1)));
        assertFalse(rule.matches(at("2026-12-27T00:00")));
        var times = rule("{times: ['07:00-09:00', '17:00-19:00']}");
        assertFalse(times.matches(at("2026-12-25T06:59")));
        assertTrue(times.matches(at("2026-12-25T07:00")));
        assertTrue(times.matches(at("2026-12-25T08:59")));
        assertFalse(times.matches(at("2026-12-25T09:00")));
        assertTrue(times.matches(at("2026-12-25T18:00")));
    }

    @Test public void datesWithoutOffsetOrTimeUseTheZoneOfTheRule() {
        assertTrue(rule("{from: '2026-12-25'}").matches(at("2026-12-25T00:00")));
        assertFalse(rule("{from: '2026-12-25'}").matches(at("2026-12-25T00:00").minusSeconds(1)));
        assertTrue(rule("{from: '2026-12-25T18:00'}").matches(at("2026-12-25T18:00")));
        // Without quotes YAML makes a date of it.
        assertTrue(rule("{from: 2026-12-25T18:00:00+08:00}").matches(at("2026-12-25T18:00")));
        var tokyo = rule("{from: '2026-12-25', zone: Asia/Tokyo}");
        assertTrue(tokyo.matches(at("2026-12-24T23:00")));
        assertFalse(tokyo.matches(at("2026-12-24T22:59")));
        assertTrue(rule("{times: '08:00-09:00', zone: Asia/Tokyo}").matches(at("2026-12-25T07:30")));
    }

    @Test public void daysLimitTheWeek() {
        var weekend = rule("{days: [sat, SUN]}");
        assertFalse(weekend.matches(at("2026-12-25T23:59")));
        assertTrue(weekend.matches(at("2026-12-26T00:00")));
        assertTrue(weekend.matches(at("2026-12-27T23:59")));
        assertFalse(weekend.matches(at("2026-12-28T00:00")));
    }

    @Test public void aSpanPastMidnightBelongsToTheDayItStartedOn() {
        var rule = rule("{days: [sat], times: ['22:00-02:00']}");
        assertFalse(rule.matches(at("2026-12-26T01:00")));
        assertFalse(rule.matches(at("2026-12-26T21:59")));
        assertTrue(rule.matches(at("2026-12-26T22:00")));
        assertTrue(rule.matches(at("2026-12-27T01:59")));
        assertFalse(rule.matches(at("2026-12-27T02:00")));
        assertFalse(rule.matches(at("2026-12-27T22:00")));
        assertTrue(rule("{times: ['22:00-24:00']}").matches(at("2026-12-25T23:59")));
        assertFalse(rule("{times: ['22:00-24:00']}").matches(at("2026-12-25T00:00")));
    }

    @Test public void everyConditionMustHold() {
        var rule = rule("{from: '2026-12-26', days: [fri, sat], times: ['10:00-11:00']}");
        assertFalse(rule.matches(at("2026-12-25T10:30")));
        assertTrue(rule.matches(at("2026-12-26T10:30")));
        assertFalse(rule.matches(at("2026-12-26T11:30")));
    }

    @Test public void unreadableRulesAreRefused() {
        for (String yaml : List.of("{form: '2026-12-25'}", "{from: soon}", "{from: '2026-12-25', until: '2026-12-25'}", "{days: [someday]}",
                "{days: []}", "{times: []}", "{times: ['7:00-9:00']}", "{times: ['09:00-09:00']}", "{times: ['24:00-01:00']}", "{zone: Mars/Base}")) refused(yaml);
        assertThrows(IllegalArgumentException.class, () -> Schedule.parse("daily", TAIPEI));
    }

    @Test public void overlappingTimesAreRefusedAlsoAcrossMidnight() {
        refused("{times: ['07:00-09:00', '08:59-10:00']}");
        refused("{times: ['07:00-12:00', '08:00-09:00']}");
        refused("{times: ['22:00-02:00', '01:00-03:00']}");
        refused("{times: ['22:00-02:00', '23:00-01:00']}");
        assertNotNull(rule("{times: ['07:00-09:00', '09:00-10:00', '22:00-07:00']}"));
    }
}
