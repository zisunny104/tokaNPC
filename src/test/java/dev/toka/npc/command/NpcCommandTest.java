package dev.toka.npc.command;

import cn.nukkit.command.data.CommandParameter;
import dev.toka.npc.util.Note;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.Assert.*;

public class NpcCommandTest {
    private static void check(Map<String, CommandParameter[]> forms) {
        var lists = new HashMap<String, List<String>>();
        for (var form : forms.values()) for (var parameter : form) {
            if (parameter.enumData == null) continue;
            var values = parameter.enumData.getValues();
            assertFalse(parameter.enumData.getName(), values.isEmpty());
            for (String value : values) assertTrue(value, value.equals(value.toLowerCase(java.util.Locale.ROOT)) && !value.contains(" "));
            var before = lists.put(parameter.enumData.getName(), values);
            assertTrue(parameter.enumData.getName(), before == null || before.equals(values));
        }
    }

    @Test public void completionIsLowerCaseAndEveryListHasOneContent() {
        check(Completion.forms(List.of("baker", "station_cat"), List.of("baker-1"), List.of("tokatrain:north"), List.of("Chuklok", "world")));
    }

    @Test public void emptyListsBecomePlainText() {
        var forms = Completion.forms(List.of(), List.of(), List.of(), List.of());
        check(forms);
        assertNull(forms.get("place")[1].enumData);
        assertNull(forms.get("one")[1].enumData);
    }

    @Test public void everyCommandOfTheHelpCanBeCompleted() throws Exception {
        var offered = new TreeSet<String>();
        Completion.forms(List.of("a"), List.of("b"), List.of("d:e"), List.of("c")).values().forEach(form -> offered.addAll(form[0].enumData.getValues()));
        var written = new TreeSet<String>();
        var matcher = java.util.regex.Pattern.compile("§e/npc ([a-z|-]+)").matcher(
                java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/lang/zh-TW.yml")));
        while (matcher.find()) written.addAll(List.of(matcher.group(1).split("\\|")));
        assertEquals(written, offered);
    }

    @Test public void rolesOfPluginsAreOfferedOnlyWhereTheyCanBeUsed() {
        var forms = Completion.forms(List.of(), List.of("baker-1"), List.of("tokatrain:north"), List.of());
        assertEquals(List.of("baker-1", "tokatrain:north"), forms.get("look")[1].enumData.getValues());
        assertEquals(List.of("baker-1"), forms.get("one")[1].enumData.getValues());
    }

    @Test public void coordinatesAreReadLikeInTheGame() {
        assertEquals(120.5, NpcCommand.coordinate("120", null, true), 0);
        assertEquals(-33.5, NpcCommand.coordinate("-34", null, true), 0);
        assertEquals(64, NpcCommand.coordinate("64", null, false), 0);
        assertEquals(1.25, NpcCommand.coordinate("1.25", null, true), 0);
        assertEquals(10.25, NpcCommand.coordinate("~", 10.25, true), 0);
        assertEquals(8.25, NpcCommand.coordinate("~-2", 10.25, true), 0);
        for (String wrong : List.of("~", "x", "", "NaN", "1e9", "999999999"))
            assertThrows(wrong, Note.Refused.class, () -> NpcCommand.coordinate(wrong, null, true));
    }
}
