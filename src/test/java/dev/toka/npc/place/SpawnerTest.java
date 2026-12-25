package dev.toka.npc.place;

import cn.nukkit.Server;
import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.LevelProvider;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.look.Look;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.util.Texts;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class SpawnerTest {
    private static Entity entity(NpcEntity.Role role) {
        Entity entity = mock(Entity.class, withSettings().extraInterfaces(NpcEntity.class));
        when(((NpcEntity) entity).role()).thenReturn(role);
        return entity;
    }

    /** A role that cannot be built takes away what is left of itself, not the other roles in its chunk. */
    @Test public void aFailedSpawnLeavesOtherRolesAlone() {
        NpcPack pack = NpcPackTest.parse(NpcPackTest.HEAD);
        var placement = PlacementStoreTest.one("demo-1").packed(pack);
        var packs = mock(PackRegistry.class);
        // Without a skin the entity cannot be constructed.
        when(packs.get("demo")).thenReturn(new PackRegistry.Loaded(pack, new Look(null, null, null, Map.of(), false, 0, 0, false, 1), List.of(), Map.of()));
        var placements = mock(PlacementStore.class);
        when(placements.all()).thenReturn(List.of(placement));
        when(placements.get("demo-1")).thenReturn(placement);
        var texts = mock(Texts.class);
        when(texts.text(anyString())).thenReturn("Talk");

        Entity half = entity(null), other = entity(new NpcEntity.Role("other-1", pack, null, "Other", ""));
        var chunk = mock(BaseFullChunk.class);
        when(chunk.getProvider()).thenReturn(mock(LevelProvider.class));
        when(chunk.getEntities()).thenReturn(Map.of(1L, half, 2L, other));
        var level = mock(Level.class);
        when(level.getChunkIfLoaded(anyInt(), anyInt())).thenReturn(chunk);
        var server = mock(Server.class);
        when(server.getLevelByName("chuklok")).thenReturn(level);
        var plugin = mock(Plugin.class);
        when(plugin.getServer()).thenReturn(server);

        var warnings = new ArrayList<String>();
        var spawner = new Spawner(plugin, packs, placements, texts, note -> warnings.add(note.key()), () -> dev.toka.npc.util.NameStyle.DEFAULT, new Owned(packs, () -> java.time.ZoneOffset.UTC));
        spawner.check();
        spawner.check();
        verify(half, atLeastOnce()).close();
        verify(other, never()).close();
        assertTrue(spawner.present().isEmpty());
        assertEquals(List.of("log.spawnFailed"), warnings);
    }
}
