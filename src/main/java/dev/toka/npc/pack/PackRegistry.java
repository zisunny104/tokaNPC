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
    private final Map<String, Loaded> loaded = new TreeMap<>();

    public PackRegistry(Path folder, Function<String, Item> items) {
        this.folder = folder;
        this.items = items;
    }

    /** @param warn receives the pack ID and one line for each problem */
    public void load(ZoneId zone, BiConsumer<String, Note> warn) throws IOException {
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
                notes.forEach(note -> warn.accept(id, note));
                found = new Loaded(pack, look, List.copyOf(notes), source);
            } catch (IOException | RuntimeException broken) {
                warn.accept(id, Note.of(broken));
                found = loaded.get(id);
                if (found == null) continue;
                warn.accept(id, new Note("warn.keptOld", found.pack().identity().version()));
            }
            var uuid = found.pack().identity().uuid();
            var other = next.values().stream().filter(one -> one.pack().identity().uuid().equals(uuid)).findFirst();
            if (other.isPresent()) warn.accept(id, new Note("err.zip.uuidTaken", other.get().pack().id()));
            else next.put(id, found);
        }
        loaded.clear();
        loaded.putAll(next);
    }

    /**
     * A pack with some fields of its npc.yml replaced, or null when there is no such pack. What a click does, click or
     * buttons, is replaced as a whole.
     *
     * @throws IllegalArgumentException when the result is not a valid pack
     */
    public Loaded variant(String id, Map<String, ?> fields, ZoneId zone) {
        Loaded base = get(id);
        if (base == null || fields.isEmpty()) return base;
        var data = new LinkedHashMap<Object, Object>(base.source());
        if (fields.containsKey("click") || fields.containsKey("buttons")) {
            data.remove("click");
            data.remove("buttons");
        }
        data.putAll(fields);
        return new Loaded(NpcPack.parse(data, id, zone), base.look(), base.notes(), base.source());
    }

    public Loaded get(String id) { return id == null ? null : loaded.get(id); }

    public Collection<Loaded> all() { return List.copyOf(loaded.values()); }

    public List<String> ids() { return List.copyOf(loaded.keySet()); }
}
