package dev.toka.npc.pack;

import dev.toka.npc.util.NameStyle;
import dev.toka.npc.util.YamlCodec;
import org.junit.Test;

import java.io.IOException;
import java.time.ZoneId;
import java.util.Map;

import static org.junit.Assert.*;

public class ReactionTest {
    private static NpcPack read(String folder, String text) throws IOException {
        Map<?, ?> data = YamlCodec.read(text);
        return NpcPack.parse(data, folder, ZoneId.of("Asia/Taipei"));
    }

    private static NpcPack role(String rest) throws IOException {
        return read("a", "id: a\nuuid: 99999999-9999-4999-8999-999999999999\nversion: 1.0.0\nformat: 1\nname: a\n" + rest);
    }

    @Test public void readsReactions() throws IOException {
        var pack = role("reactions:\n  - {on: near, play: wave, say: hi, cooldown: 30}\n  - {on: click, play: swing}\n");
        assertTrue(pack.notes().toString(), pack.notes().isEmpty());
        assertEquals(2, pack.reactions().size());
        assertEquals("near", pack.reactions().get(0).on());
        assertEquals(30, pack.reactions().get(0).cooldown());
    }

    @Test public void showsTitleAndName() throws IOException {
        var pack = role("title: Baker\n");
        assertEquals("§a[Baker§6-§aa§a]", pack.display("", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("§a[Baker§6-§aMai§a]", pack.display("Mai", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("§a[§aa§a]", role("").display("", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("<T:a>", role("title: T\n").display("", new NameStyle("${prefix}<${title}${name}>", ":", "")));
    }

    @Test public void skipsWhatItCannotRead() throws IOException {
        var pack = role("reactions:\n  - {on: train.arrive, say: hi}\n  - {on: near, play: fly}\n  - {on: near}\n"
                + "  - {on: near, say: hi, require: []}\n  - {on: near, say: hi, cooldown: -1}\n");
        assertTrue(pack.reactions().isEmpty());
        assertEquals(5, pack.notes().size());
        assertTrue(role("entity: cat\nreactions:\n  - {on: near, play: wave}\n").reactions().isEmpty());
    }
}
