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
        assertEquals("§f[Baker§6-§fa§f]", pack.display("", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("§f[Baker§6-§fMai§f]", pack.display("Mai", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("§f[§fa§f]", role("").display("", NameStyle.DEFAULT).replace("§r", ""));
        assertEquals("<T:a>", role("title: T\n").display("", new NameStyle("${prefix}<${title}${name}>", ":", "")));
    }

    @Test public void readsOutcomesEventsAndLimits() throws IOException {
        var pack = role("reactions:\n  - {on: success, play: clap}\n  - {on: refused, say: no}\n"
                + "  - {on: train.arrive, say: hi, permission: a.b, require: [{id: quest.done, args: {n: '1'}}]}\n");
        assertTrue(pack.notes().toString(), pack.notes().isEmpty());
        assertEquals("train.arrive", pack.reactions().get(2).on());
        assertEquals("quest.done", pack.reactions().get(2).require().get(0).id());
    }

    @Test public void readsPoses() throws IOException {
        var pack = role("pose:\n  - {name: sleep, when: {times: ['22:00-06:00']}}\n  - sneak\n");
        assertTrue(pack.notes().toString(), pack.notes().isEmpty());
        assertEquals("sleep", pack.poses().get(0).name());
        assertEquals("sneak", pack.poses().get(1).name());
        assertEquals(1, role("pose: dance\n").notes().size());
    }

    @Test public void readsSounds() throws IOException {
        var pack = role("entity: cat\nreactions:\n  - {on: click, sound: mob.cat.meow}\n");
        assertEquals("mob.cat.meow", pack.reactions().get(0).sound());
        assertTrue(role("reactions:\n  - {on: click, sound: 'Bad Name'}\n").reactions().isEmpty());
    }

    @Test public void ownColoursWin() throws IOException {
        var pack = role("title: §6T\n");
        assertEquals("§f[§6T§6-§f§cRed§f]", pack.display("§cRed", NameStyle.DEFAULT).replace("§r", ""));
    }

    @Test public void skipsWhatItCannotRead() throws IOException {
        var pack = role("reactions:\n  - {on: train., say: hi}\n  - {on: near, play: fly}\n  - {on: near}\n"
                + "  - {on: near, say: hi, require: [{id: bad}]}\n  - {on: near, say: hi, cooldown: -1}\n");
        assertTrue(pack.reactions().isEmpty());
        assertEquals(5, pack.notes().size());
        assertTrue(role("entity: cat\nreactions:\n  - {on: near, play: wave}\n").reactions().isEmpty());
    }
}
