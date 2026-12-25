package dev.toka.npc.pack;

import dev.toka.npc.util.Note;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class PackRegistryTest {
    private static final String CAT = "id: cat\nuuid: 99999999-9999-4999-8999-999999999999\nversion: 1.0.0\nformat: 1\nentity: cat\nname: Cat\n";
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private PackRegistry packs;
    private Path spec;

    @Before public void folder() throws IOException {
        spec = temporary.newFolder("cat").toPath().resolve("npc.yml");
        packs = new PackRegistry(temporary.getRoot().toPath(), id -> null, pack -> List.of(new Note("warn.modelChanged")));
    }

    private List<Note> load(String text) throws IOException {
        Files.writeString(spec, text);
        return packs.load(ZoneOffset.UTC, (id, note) -> { });
    }

    @Test public void saysWhichPacksFailed() throws IOException {
        assertEquals("pack.failed", load("id: cat\n").getFirst().key());
        assertNull(packs.get("cat"));
        assertEquals(List.of(), load(CAT));
        assertEquals("warn.modelChanged", packs.get("cat").notes().getFirst().key());
        var failed = load(CAT + "x: [").getFirst();
        assertEquals("pack.failedKept", failed.key());
        assertEquals("err.yamlAt", ((Note) failed.args()[1]).key());
        assertNotNull(packs.get("cat"));
    }

    @Test public void fieldsThatWouldBeIgnoredAreRefused() throws IOException {
        // The pack's own mistakes, even the same one, are not those of the plugin.
        load(CAT + "colour: red\nreactions:\n  - {on: near, play: fly}\n");
        assertEquals("Mai", packs.variant("cat", Map.of("name", "Mai", "title", "T"), ZoneOffset.UTC).pack().name());
        for (Map<String, ?> wrong : List.<Map<String, ?>>of(
                Map.of("reactions", List.of(Map.of("on", "near", "play", "fly"))),
                Map.of("look-at-player", "maybe"), Map.of("name-visible", "sometimes"), Map.of("name", ""),
                Map.of("click", Map.of("action", "ab.one", "colour", "red")),
                Map.of("buttons", List.of(Map.of("label", "a", "buttons", List.of(Map.of("label", "b", "text", "c", "colour", "red")))))))
            assertThrows(wrong.toString(), IllegalArgumentException.class, () -> packs.variant("cat", wrong, ZoneOffset.UTC));
    }
}
