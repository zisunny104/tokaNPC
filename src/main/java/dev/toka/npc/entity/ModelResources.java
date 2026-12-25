package dev.toka.npc.entity;

import cn.nukkit.resourcepacks.ResourcePack;
import cn.nukkit.resourcepacks.ZippedResourcePack;
import dev.toka.npc.pack.ModelPacks;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.util.Note;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Registers the custom models of the role packs when the server starts, and knows afterwards what keeps one from being shown. */
public final class ModelResources {
    private final Path packs;
    /** What the clients get for each role pack, as {@link ModelPacks#fingerprint} saw it. */
    private final Map<String, String> sent = new HashMap<>();
    private final Map<String, Note> broken = new HashMap<>();

    /** @param packs the folder of the role packs */
    public ModelResources(Path packs) { this.packs = packs; }

    /**
     * Registers the models and returns their resource packs, which every client gets. A resource pack that cannot be read
     * leaves out only its own model.
     *
     * @param cache where the resource packs are written as ZIP files
     */
    public List<ResourcePack> load(Path cache) throws IOException {
        var out = new ArrayList<ResourcePack>();
        for (var found : ModelPacks.find(packs, cache, (pack, failure) -> broken.put(pack, unreadable(failure)))) {
            ResourcePack resources;
            try {
                resources = new ZippedResourcePack(found.resources().toFile());
                // Read later by the core for all packs at once, where a wrong one would stop the others.
                resources.getPackId();
                resources.getPackVersion();
            } catch (RuntimeException failure) {
                broken.put(found.pack(), unreadable(failure));
                continue;
            }
            if (!Models.register(found.model())) continue;
            out.add(resources);
            sent.put(found.pack(), found.fingerprint());
        }
        return out;
    }

    private static Note unreadable(Exception failure) { return new Note("warn.modelBroken", Note.of(failure)); }

    /** Why the model of a pack is not shown, or not in its present state; empty when all is well or the pack has none. */
    public List<Note> notes(NpcPack pack) {
        if (pack.model().isEmpty()) return List.of();
        if (Models.taken(pack.model())) return List.of(new Note("warn.modelTaken", pack.model()));
        if (broken.containsKey(pack.id())) return List.of(broken.get(pack.id()));
        if (Models.definition(pack.model()) == null) return List.of(new Note("log.modelMissing", pack.model()));
        boolean same = ModelPacks.fingerprint(packs.resolve(pack.id())).equals(sent.getOrDefault(pack.id(), ""));
        return same ? List.of() : List.of(new Note("warn.modelChanged"));
    }
}
