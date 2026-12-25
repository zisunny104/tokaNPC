package dev.toka.npc.pack;

import cn.nukkit.item.Item;
import dev.toka.npc.look.Look;
import dev.toka.npc.look.LookResolver;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.YamlCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** The role packs in npcs/. A pack that turns unreadable keeps its last good version until the server stops. */
public final class PackRegistry {
    /**
     * @param notes  what was ignored or replaced while reading
     * @param source npc.yml as read, so that a copy with other fields can be made
     */
    public record Loaded(NpcPack pack, Look look, List<Note> notes, Map<?, ?> source) {}

    private final Path folder;
    private final Function<String, Item> items;
    private final Function<NpcPack, List<Note>> inspector;
    private final Map<String, Loaded> loaded = new TreeMap<>();

    public PackRegistry(Path folder, Function<String, Item> items) { this(folder, items, pack -> List.of()); }

    /** @param inspector finds what else is wrong with a pack that was read; it goes to the notes of that pack */
    public PackRegistry(Path folder, Function<String, Item> items, Function<NpcPack, List<Note>> inspector) {
        this.folder = folder;
        this.items = items;
        this.inspector = inspector;
    }

    /**
     * Reads all packs again.
     *
     * @param warn receives the pack ID and one line for each problem
     * @return the packs that could not be read or used, with the reasons, for the administrator
     */
    public List<Note> load(ZoneId zone, BiConsumer<String, Note> warn) throws IOException {
        var failed = new ArrayList<Note>();
        Files.createDirectories(folder);
        List<Path> folders;
        try (var files = Files.list(folder)) {
            folders = files.filter(path -> Files.isRegularFile(path.resolve(NpcPack.FILE))).sorted().toList();
        }
        var next = new TreeMap<String, Loaded>();
        for (Path path : folders) {
            String id = path.getFileName().toString();
            Loaded found;
            try {
                Map<?, ?> source = YamlCodec.read(Files.readString(path.resolve(NpcPack.FILE)));
                NpcPack pack = NpcPack.parse(source, id, zone);
                var notes = new ArrayList<>(pack.notes());
                Look look = LookResolver.resolve(pack.appearance(), path, items, notes::add);
                notes.addAll(inspector.apply(pack));
                notes.forEach(note -> warn.accept(id, note));
                found = new Loaded(pack, look, List.copyOf(notes), source);
            } catch (IOException | RuntimeException broken) {
                Note why = Note.of(broken);
                warn.accept(id, why);
                found = loaded.get(id);
                failed.add(found == null ? new Note("pack.failed", id, why) : new Note("pack.failedKept", id, why, found.pack().identity().version()));
                if (found == null) continue;
                warn.accept(id, new Note("warn.keptOld", found.pack().identity().version()));
            }
            var uuid = found.pack().identity().uuid();
            var other = next.values().stream().filter(one -> one.pack().identity().uuid().equals(uuid)).findFirst();
            if (other.isPresent()) {
                var why = new Note("err.zip.uuidTaken", other.get().pack().id());
                warn.accept(id, why);
                failed.add(new Note("pack.failed", id, why));
            } else next.put(id, found);
        }
        loaded.clear();
        loaded.putAll(next);
        return failed;
    }

    /**
     * A pack with some fields of its npc.yml replaced, or null when there is no such pack. What a click does, click or
     * buttons, is replaced as a whole.
     *
     * @throws IllegalArgumentException when the result is not a valid pack, or part of a replaced field would be ignored
     */
    public Loaded variant(String id, Map<String, ?> fields, ZoneId zone) {
        Loaded base = get(id);
        if (base == null || fields.isEmpty()) return base;
        var data = new LinkedHashMap<Object, Object>(base.source());
        if (fields.containsKey("click") || fields.containsKey("buttons")) {
            data.remove("click");
            data.remove("buttons");
        }
        // What the rest of the pack is told is its own matter; anything beyond that comes from the fields. A pack needs a name.
        fields.keySet().forEach(data::remove);
        data.put("name", fields.containsKey("name") ? fields.get("name") : base.source().get("name"));
        var usual = new ArrayList<>(NpcPack.parse(data, id, zone).notes().stream().map(Note::toString).toList());
        data.putAll(fields);
        NpcPack pack = NpcPack.parse(data, id, zone);
        for (Note note : pack.notes()) if (!usual.remove(note.toString())) throw new Note.Refused(note.key(), note.args());
        if (fields.containsKey("click") && pack.click() != null) refuseHidden(List.of(pack.click()));
        if (fields.containsKey("buttons")) refuseHidden(pack.buttons());
        return new Loaded(pack, base.look(), base.notes(), base.source());
    }

    private static void refuseHidden(List<NpcPack.Button> buttons) {
        for (var button : buttons) {
            if (button.hidden() != null) throw new Note.Refused(button.hidden().key(), button.hidden().args());
            refuseHidden(button.buttons());
        }
    }

    public Loaded get(String id) { return id == null ? null : loaded.get(id); }

    public Collection<Loaded> all() { return List.copyOf(loaded.values()); }

    public List<String> ids() { return List.copyOf(loaded.keySet()); }
}
