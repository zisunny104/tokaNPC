package dev.toka.npc;

import cn.nukkit.item.Item;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** The role packs in npcs/. A pack that turns unreadable keeps its last good version until the server stops. */
final class Packs {
    /** @param notes what was ignored or replaced while reading */
    record Loaded(NpcPack pack, Look look, List<Note> notes) {}

    private final Path folder;
    private final Function<String, Item> items;
    private final Map<String, Loaded> loaded = new TreeMap<>();

    Packs(Path folder, Function<String, Item> items) {
        this.folder = folder;
        this.items = items;
    }

    /** @param warn receives the pack ID and one line for each problem */
    void load(ZoneId zone, BiConsumer<String, Note> warn) throws IOException {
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
                NpcPack pack = NpcPack.parse(Yamls.read(Files.readString(path.resolve(NpcPack.FILE))), id, zone);
                var notes = new ArrayList<>(pack.notes());
                Look look = Looks.resolve(pack.appearance(), path, items, notes::add);
                notes.forEach(note -> warn.accept(id, note));
                found = new Loaded(pack, look, List.copyOf(notes));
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

    Loaded get(String id) { return id == null ? null : loaded.get(id); }

    Collection<Loaded> all() { return List.copyOf(loaded.values()); }

    List<String> ids() { return List.copyOf(loaded.keySet()); }
}
