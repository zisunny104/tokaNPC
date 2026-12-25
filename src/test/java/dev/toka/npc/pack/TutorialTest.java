package dev.toka.npc.pack;

import dev.toka.npc.look.LookResolver;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.Schedule;
import dev.toka.npc.util.YamlCodec;
import cn.nukkit.item.Item;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.Assert.*;
import static org.mockito.Mockito.mock;

/** Every example of the tutorial is what the plugin reads. */
public class TutorialTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Taipei");

    @Test public void everyExampleLoads() throws IOException {
        var blocks = Pattern.compile("(?ms)^( *)```yaml\\n(.*?)^ *```").matcher(Files.readString(Path.of("docs/TUTORIAL.md")).replace("\r\n", "\n"));
        int packs = 0, rules = 0, parts = 0;
        while (blocks.find()) {
            String text = blocks.group(2).replaceAll("(?m)^" + blocks.group(1), "");
            Map<?, ?> data = YamlCodec.read(text);
            if (data.containsKey("uuid")) {
                packs++;
                var pack = NpcPack.parse(data, String.valueOf(data.get("id")), ZONE);
                assertTrue(pack.id() + pack.notes(), pack.notes().isEmpty());
                if (pack.click() != null) assertNull(pack.click().hidden());
                pack.buttons().forEach(button -> assertNull(button.label(), button.hidden()));
                var warnings = new ArrayList<Note>();
                // A skin is a file beside the pack, which an example does not have.
                LookResolver.resolve(pack.appearance(), Path.of("target/none"), id -> mock(Item.class), note -> { if (!note.key().equals("warn.skin")) warnings.add(note); });
                assertTrue(pack.id() + warnings, warnings.isEmpty());
            } else if (data.containsKey("npcs")) {
                for (Object row : ((Map<?, ?>) data.get("npcs")).values()) {
                    Schedule.parse(((Map<?, ?>) row).get("when"), ZONE);
                    rules++;
                }
            } else {
                // A part of a pack: completed into one.
                parts++;
                var whole = new java.util.LinkedHashMap<Object, Object>(data);
                whole.putAll(Map.of("id", "part", "uuid", "99999999-9999-4999-8999-999999999999", "version", "1.0.0", "format", 1, "name", "part"));
                assertTrue(NpcPack.parse(whole, "part", ZONE).notes().isEmpty());
            }
        }
        assertEquals(6, packs);
        assertTrue(rules >= 3 && parts >= 3);
    }
}
