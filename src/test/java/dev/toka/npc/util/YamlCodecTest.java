package dev.toka.npc.util;

import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class YamlCodecTest {
    @Test public void aliasesMayRepeatButNotRunAway() {
        assertEquals(Map.of("a", List.of("x"), "b", List.of("x")), YamlCodec.read("a: &one [x]\nb: *one"));
        // A list that holds itself, and one that doubles twenty-five times: printing either in a warning would never end.
        var doubling = new StringBuilder("a0: &a0 [x, x]\n");
        for (int i = 1; i <= 25; i++) doubling.append("a%d: &a%d [*a%d, *a%d]\n".formatted(i, i, i - 1, i - 1));
        for (String endless : List.of("scale: &a [[*a]]", "scale: &a {b: {c: *a}}", doubling.toString()))
            assertThrows(endless, Note.Refused.class, () -> YamlCodec.read(endless));
    }

    @Test public void aMistakeSaysWhereItIs() {
        for (String wrong : List.of("a: 1\nb: x: y\n", "a: 1\na: 2\n")) {
            var note = assertThrows(wrong, Note.Refused.class, () -> YamlCodec.read(wrong)).note();
            assertEquals("err.yamlAt", note.key());
            assertEquals(2, note.args()[0]);
        }
    }

    @Test public void onlyPlainMappingsAreRead() {
        for (String wrong : List.of("[a]", "", "a: 1\na: 2", "a: !!java.util.Date 2026-12-25"))
            assertThrows(wrong, Note.Refused.class, () -> YamlCodec.read(wrong));
    }
}
