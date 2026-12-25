package dev.toka.npc.place;

import dev.toka.npc.util.Note;
import dev.toka.npc.util.Schedule;
import dev.toka.npc.util.YamlCodec;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;

public class PlacementStoreTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final List<String> warnings = new ArrayList<>();
    private Path file;

    @Before public void file() { file = temporary.getRoot().toPath().resolve("npcs.yml"); }

    static Placement one(String id) {
        return new Placement(id, "baker", UUID.fromString("0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a10"), "chuklok", 120.5, 64, -33.5, 90,
                false, "", Schedule.ALWAYS, Map.of(), Map.of());
    }

    private PlacementStore read() {
        var placements = new PlacementStore(file);
        placements.load(ZoneOffset.UTC, (id, note) -> warnings.add(id + " " + note.key()));
        return placements;
    }

    @Test public void whatIsSavedIsReadBack() {
        var placements = read();
        var rule = Schedule.parse(YamlCodec.read("{from: '2026-12-24', days: [sat], times: ['07:00-09:00']}"), ZoneOffset.UTC);
        placements.put(one("baker-1").named("§6名字").hidden(true).during(rule));
        placements.put(one("baker-2"));
        var again = read();
        assertEquals(List.of("baker-1", "baker-2"), again.ids());
        var first = again.get("baker-1");
        assertEquals("§6名字", first.name());
        assertTrue(first.hidden());
        assertEquals(rule.source(), first.whenText());
        assertEquals(120.5, first.x(), 0);
        assertEquals(-3, first.chunkZ());
        assertEquals(90, first.yaw(), 0);
        assertTrue(again.remove("baker-2"));
        assertFalse(again.remove("baker-2"));
        assertEquals(List.of("baker-1"), read().ids());
        assertTrue(warnings.isEmpty());
    }

    @Test public void aBrokenFileKeepsWhatIsInMemoryAndIsNotOverwritten() throws IOException {
        var placements = read();
        placements.put(one("baker-1"));
        String good = Files.readString(file);
        for (String broken : List.of("npcs: [", "format: 2\nnpcs: {}", good.replace("world: chuklok", "world: ''"), good.replace("120.5", "far"))) {
            Files.writeString(file, broken);
            assertThrows(broken, Note.Refused.class, () -> placements.load(ZoneOffset.UTC, (id, note) -> { }));
            assertEquals(List.of("baker-1"), placements.ids());
            var refused = assertThrows(Note.Refused.class, () -> placements.put(one("baker-2")));
            assertEquals("err.file.broken", refused.note().key());
            assertNotNull(placements.broken());
            assertEquals(List.of("baker-1"), placements.ids());
            assertEquals(broken, Files.readString(file));
        }
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test public void aFileBrokenFromTheStartSaysWhere() throws IOException {
        Files.writeString(file, "format: 1\nnpcs:\n  a: [\n");
        var placements = new PlacementStore(file);
        assertThrows(Note.Refused.class, () -> placements.load(ZoneOffset.UTC, (id, note) -> { }));
        assertEquals("err.yamlAt", placements.broken().key());
        assertEquals("err.file.broken", assertThrows(Note.Refused.class, () -> placements.put(one("baker-1"))).note().key());
        Files.writeString(file, "format: 1\n");
        assertEquals("err.file.changed", assertThrows(Note.Refused.class, () -> placements.put(one("baker-1"))).note().key());
        placements.load(ZoneOffset.UTC, (id, note) -> fail());
        assertNull(placements.broken());
        placements.put(one("baker-1"));
    }

    @Test public void aFileChangedByHandIsNotOverwritten() throws IOException {
        var placements = read();
        placements.put(one("baker-1"));
        Files.writeString(file, Files.readString(file) + "# by hand\n");
        assertThrows(Note.Refused.class, () -> placements.remove("baker-1"));
        assertNotNull(placements.get("baker-1"));
        placements.load(ZoneOffset.UTC, (id, note) -> fail());
        assertTrue(placements.remove("baker-1"));
    }

    @Test public void fieldsOfLaterVersionsAreKept() throws IOException {
        read().put(one("baker-1"));
        Files.writeString(file, Files.readString(file).replace("    when: {}", "    when: {}\n    behavior: {type: patrol, points: ['1,2,3,0']}"));
        var placements = read();
        placements.put(placements.get("baker-1").hidden(true));
        assertEquals(Map.of("type", "patrol", "points", List.of("1,2,3,0")), read().get("baker-1").extra().get("behavior"));
    }

    @Test public void anUnreadableTimeRuleKeepsTheRoleAway() throws IOException {
        read().put(one("baker-1"));
        Files.writeString(file, Files.readString(file).replace("when: {}", "when: {moon: full}"));
        var placements = read();
        assertEquals(List.of("baker-1 warn.when"), warnings);
        assertNull(placements.get("baker-1").when());
        placements.put(placements.get("baker-1").hidden(false));
        assertTrue(Files.readString(file).contains("moon: full"));
        assertEquals(Set.of(), Spawner.wanted(placements.all(), p -> true, p -> true, Instant.now()));
    }

    @Test public void idsAreLowerCaseAndCounted() {
        var placements = read();
        assertEquals("station-cat-1", placements.nextId("station_cat"));
        placements.put(one("baker-1"));
        placements.put(one("baker-3"));
        assertEquals("baker-2", placements.nextId("baker"));
        for (String id : List.of("Baker", "baker_1", "", "-a", "a b", "x".repeat(41)))
            assertThrows(id, Note.Refused.class, () -> placements.put(one(id)));
    }

    @Test public void onlyWhatShouldBeSeenIsWanted() {
        Instant now = Instant.parse("2026-12-25T12:00:00Z");
        var past = Schedule.parse(Map.of("until", "2026-12-25"), ZoneOffset.UTC);
        var today = Schedule.parse(Map.of("from", "2026-12-25"), ZoneOffset.UTC);
        var all = List.of(one("shown"), one("hidden").hidden(true), one("over").during(past), one("today").during(today), one("unloaded"), one("no-pack"));
        assertEquals(Set.of("shown", "today"), Spawner.wanted(all, p -> !p.id().equals("no-pack"), p -> !p.id().equals("unloaded"), now));
    }

    @Test public void rolesFaceThePlayer() {
        assertArrayEquals(new double[]{0, 0}, Gaze.facing(0, 0, 5), 0.01);
        assertArrayEquals(new double[]{270, 0}, Gaze.facing(5, 0, 0), 0.01);
        assertArrayEquals(new double[]{90, 0}, Gaze.facing(-5, 0, 0), 0.01);
        assertArrayEquals(new double[]{180, -45}, Gaze.facing(0, 5, -5), 0.01);
        assertArrayEquals(new double[]{0, 0}, Gaze.facing(0, 0, 0), 0.01);
    }
}
