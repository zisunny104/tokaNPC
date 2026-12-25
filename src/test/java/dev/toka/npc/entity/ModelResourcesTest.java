package dev.toka.npc.entity;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.entity.custom.EntityManager;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.util.Note;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class ModelResourcesTest {
    private static final String MANIFEST = "{\"format_version\": 2, \"header\": {\"name\": \"a\", \"description\": \"a\", \"uuid\": \"%s\", \"version\": [1, 0, 0]}, \"modules\": []}";
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private Path pack(String id, String model, String manifest) throws IOException {
        Path resources = Files.createDirectories(temporary.getRoot().toPath().resolve("npcs").resolve(id).resolve("resource_pack"));
        Files.writeString(resources.resolveSibling("npc.yml"), "model: " + model + "\n");
        Files.writeString(resources.resolve("manifest.json"), manifest);
        return resources;
    }

    private static NpcPack role(String id, String model) {
        NpcPack pack = mock(NpcPack.class);
        when(pack.id()).thenReturn(id);
        when(pack.model()).thenReturn(model);
        return pack;
    }

    private static List<String> keys(List<Note> notes) { return notes.stream().map(Note::key).toList(); }

    @Test public void aBadResourcePackOrATakenModelLeavesTheOthers() throws IOException {
        pack("a-broken", "tokatest:broken", "nonsense");
        // Read by the core only when all packs are put together.
        pack("b-uuid", "tokatest:uuid", MANIFEST.formatted("not-a-uuid"));
        pack("c-taken", "tokatest:taken", MANIFEST.formatted("0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a11"));
        Path good = pack("d-good", "tokatest:good", MANIFEST.formatted("0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a12"));
        abstract class Other extends Entity implements CustomEntity {
            Other() { super(null, null); }
        }
        EntityManager.get().registerDefinition(EntityDefinition.builder().identifier("tokatest:taken").implementation(Other.class).build());

        var models = new ModelResources(temporary.getRoot().toPath().resolve("npcs"));
        assertEquals(1, models.load(temporary.getRoot().toPath().resolve("cache")).size());
        assertEquals(List.of("warn.modelBroken"), keys(models.notes(role("a-broken", "tokatest:broken"))));
        assertEquals(List.of("warn.modelBroken"), keys(models.notes(role("b-uuid", "tokatest:uuid"))));
        assertEquals(List.of("warn.modelTaken"), keys(models.notes(role("c-taken", "tokatest:taken"))));
        assertFalse(Models.register("tokatest:taken"));
        assertEquals(List.of(), models.notes(role("d-good", "tokatest:good")));
        assertEquals(List.of(), models.notes(NpcPackTest.parse(NpcPackTest.HEAD)));
        assertEquals(List.of("log.modelMissing"), keys(models.notes(role("e-new", "tokatest:new"))));

        Files.writeString(good.resolve("more.json"), "{}");
        assertEquals(List.of("warn.modelChanged"), keys(models.notes(role("d-good", "tokatest:good"))));
    }
}
