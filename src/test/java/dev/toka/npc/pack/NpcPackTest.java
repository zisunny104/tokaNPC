package dev.toka.npc.pack;

import dev.toka.npc.look.LookResolver;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.YamlCodec;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class NpcPackTest {
    public static final String HEAD = "id: demo\nuuid: 0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a11\nversion: 1.0.0\nformat: 1\nname: Demo\n";

    public static NpcPack parse(String yaml) { return NpcPack.parse(YamlCodec.read(yaml), "demo", ZoneOffset.UTC); }

    private static void refused(String key, String yaml) {
        var refused = assertThrows(yaml, Note.Refused.class, () -> parse(yaml));
        assertEquals(yaml, key, refused.note().key());
    }

    private static String nested(int depth) {
        String row = "{label: L, text: T}";
        for (int i = 1; i < depth; i++) row = "{label: L, buttons: [" + row + "]}";
        return HEAD + "buttons: [" + row + "]";
    }

    @Test public void theFewestFieldsGiveDefaults() {
        var pack = parse(HEAD);
        assertEquals("player", pack.appearance().entity());
        assertEquals(1, pack.appearance().scale(), 0);
        assertEquals(NpcPack.NameMode.ALWAYS, pack.nameMode());
        assertTrue(pack.looksAtPlayer());
        assertTrue(pack.buttons().isEmpty() && pack.greeting().isEmpty() && pack.notes().isEmpty());
    }

    @Test public void aFullPackIsRead() {
        var pack = parse(HEAD + """
                entity: player
                skin: skin.png
                arms: slim
                hand: minecraft:bread
                armor: {head: minecraft:leather_helmet}
                baby: false
                variant: 2
                color: 3
                pose: sit
                scale: 1.5
                name-visible: look
                look-at-player: false
                greeting: [Hi, Hello]
                use-text: Talk
                buttons:
                  - label: Claim
                    icon: textures/items/bread
                    action: rewards.claim
                    args: {activity: bread, count: 2}
                    require: [{id: quests.done, args: {quest: one}}]
                    reply: Enjoy
                    permission: demo.use
                    when: {times: ['07:00-09:00']}
                  - label: More
                    buttons:
                      - {label: Read, text: [One, Two]}
                """);
        assertTrue(pack.notes().toString(), pack.notes().isEmpty());
        assertTrue(pack.appearance().slim());
        assertTrue(pack.appearance().sitting());
        assertEquals(Map.of("head", "minecraft:leather_helmet"), pack.appearance().armor());
        assertEquals(List.of("Hi", "Hello"), pack.greeting());
        var claim = pack.buttons().getFirst();
        assertEquals(Map.of("activity", "bread", "count", "2"), claim.args());
        assertEquals("quests.done", claim.require().getFirst().id());
        assertEquals(Map.of("done", List.of("Enjoy")), claim.reply());
        assertTrue(claim.when().matches(Instant.parse("2026-12-25T07:00:00Z")));
        assertFalse(claim.when().matches(Instant.parse("2026-12-25T09:00:00Z")));
        assertNull(claim.hidden());
        assertEquals(List.of("One", "Two"), pack.buttons().get(1).buttons().getFirst().text());
    }

    @Test public void aWrongIdentityOrNameRefusesThePack() {
        refused("err.pack.missing", HEAD.replace("uuid", "uid"));
        refused("err.pack.id", HEAD.replace("id: demo", "id: other"));
        refused("err.pack.uuid", HEAD.replace("0b0f0b52-6a0e", "1-1"));
        refused("err.pack.uuid", HEAD.replace("0b0f0b52-", "b52-"));
        refused("err.pack.version", HEAD.replace("1.0.0", "1.0"));
        refused("err.pack.format", HEAD.replace("format: 1", "format: 2"));
        refused("err.pack.name", HEAD.replace("Demo", "''"));
        refused("err.pack.name", HEAD.replace("Demo", "x".repeat(49)));
        refused("err.yamlAt", HEAD + "name: Twice\n");
    }

    @Test public void aWrongButtonRefusesThePack() {
        refused("err.pack.buttons", HEAD + "buttons: text");
        refused("err.pack.buttons", HEAD + "buttons: [" + "{label: L, text: T},".repeat(17) + "]");
        refused("err.pack.button", HEAD + "buttons: [{text: T}]");
        refused("err.pack.kind", HEAD + "buttons: [{label: L}]");
        refused("err.pack.kind", HEAD + "buttons: [{label: L, action: demo.run, text: T}]");
        refused("err.pack.kind", HEAD + "buttons: [{label: L, text: T, buttons: [{label: L, text: T}]}]");
        refused("err.pack.button", HEAD + "buttons: [{label: L, action: run}]");
        refused("err.pack.button", HEAD + "buttons: [{label: L, action: demo.run, args: {npc.id: x}}]");
        refused("err.pack.button", HEAD + "buttons: [{label: L, action: demo.run, args: {list: [1]}}]");
        refused("err.pack.button", HEAD + "buttons: [{label: L, text: T, require: [demo.test]}]");
        refused("err.pack.when", HEAD + "buttons: [{label: L, text: T, when: {days: [someday]}}]");
        refused("err.pack.depth", nested(4));
        assertEquals(1, parse(nested(3)).buttons().size());
    }

    @Test public void aClickIsAButtonWithoutAFace() {
        var click = parse(HEAD + "click: {action: demo.run, args: {a: 1}, permission: demo.vip, reply: {done: Hi, sold-out: [No way, Gone]}}").click();
        assertEquals("demo.run", click.action());
        assertEquals("demo.vip", click.permission());
        assertEquals(Map.of("done", List.of("Hi"), "sold-out", List.of("No way", "Gone")), click.reply());
        assertNull(parse(HEAD).click());
        assertNotNull(parse(HEAD + "click: {action: demo.run, limit: 3}").click().hidden());
        refused("err.pack.button", HEAD + "click: demo.run");
        for (String shown : List.of("label: L", "icon: i", "text: T", "buttons: []")) refused("err.pack.button", HEAD + "click: {action: demo.run, " + shown + "}");
        refused("err.pack.kind", HEAD + "click: {reply: Hi}");
        refused("err.pack.button", HEAD + "click: {action: demo.run, reply: {'Sold out': Gone}}");
        refused("err.pack.click", HEAD + "click: {action: demo.run}\nbuttons: [{label: L, text: T}]");
    }

    @Test public void aButtonWithAnUnknownRestrictionStaysButHides() {
        for (String more : List.of("limit: 3", "when: {moon: full}", "require: [{id: demo.test, not: true}]")) {
            var pack = parse(HEAD + "buttons: [{label: L, text: T, " + more + "}, {label: M, text: T}]");
            assertNotNull(more, pack.buttons().getFirst().hidden());
            assertNull(pack.buttons().get(1).hidden());
        }
        assertNotNull(parse(HEAD + "buttons: [{label: L, video: x}]").buttons().getFirst().hidden());
    }

    @Test public void wrongAppearanceOptionsOnlyLeaveANote() {
        var pack = parse(HEAD + "arms: thin\nbaby: 3\nvariant: -1\ncolor: red\nscale: 9\npose: [fly]\nname-visible: no\narmor: {tail: x}\nglow: true\n");
        assertEquals(pack.notes().toString(), 9, pack.notes().size());
        assertFalse(pack.appearance().slim() || pack.appearance().baby());
        assertEquals(1, pack.appearance().scale(), 0);
        assertEquals("warn.unknownField", pack.notes().getFirst().key());
    }

    @Test public void versionsCompareByNumber() {
        assertTrue(NpcPack.Version.parse("1.10.0").compareTo(NpcPack.Version.parse("1.9.9")) > 0);
        assertEquals(0, NpcPack.Version.parse("0.1.0").compareTo(NpcPack.Version.parse("0.1.0")));
    }

    @Test public void brokenPacksKeepTheOldVersionAndAUuidIsUsedOnce() throws Exception {
        Path folder = Files.createTempDirectory("npcs");
        Path file = Files.createDirectories(folder.resolve("demo")).resolve("npc.yml");
        Files.writeString(file, HEAD);
        var warnings = new java.util.ArrayList<String>();
        var packs = new PackRegistry(folder, id -> null);
        packs.load(ZoneOffset.UTC, (id, note) -> warnings.add(id + " " + note.key()));
        assertTrue(warnings.toString(), warnings.isEmpty());
        assertTrue(packs.get("demo").look().skin().isValid());

        Files.writeString(file, HEAD + "buttons: 5");
        packs.load(ZoneOffset.UTC, (id, note) -> warnings.add(id + " " + note.key()));
        assertEquals(List.of("demo err.pack.buttons", "demo warn.keptOld"), warnings);
        assertNotNull(packs.get("demo"));

        warnings.clear();
        Files.writeString(file, HEAD);
        Files.writeString(Files.createDirectories(folder.resolve("twin")).resolve("npc.yml"), HEAD.replace("id: demo", "id: twin"));
        packs.load(ZoneOffset.UTC, (id, note) -> warnings.add(id + " " + note.key()));
        assertEquals(List.of("twin err.zip.uuidTaken"), warnings);
        assertEquals(List.of("demo"), packs.ids());
    }

    @Test public void theShippedPacksAreRight() throws Exception {
        try (var folders = Files.list(Path.of("packs"))) {
            for (Path folder : folders.toList()) {
                var pack = NpcPack.parse(YamlCodec.read(Files.readString(folder.resolve("npc.yml"))), folder.getFileName().toString(), ZoneOffset.UTC);
                var notes = new java.util.ArrayList<>(pack.notes());
                var look = LookResolver.resolve(pack.appearance(), folder, id -> org.mockito.Mockito.mock(cn.nukkit.item.Item.class), notes::add);
                assertTrue(folder + " " + notes, notes.isEmpty());
                if (look.species() == null) assertTrue(look.skin().isValid());
                pack.buttons().forEach(button -> assertNull(button.hidden()));
                if (pack.click() != null) assertNull(pack.click().hidden());
            }
        }
    }
}
