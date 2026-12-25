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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class SpawnerTest {
    private static Entity entity(NpcEntity.Role role) {
        Entity entity = mock(Entity.class, withSettings().extraInterfaces(NpcEntity.class));
        when(((NpcEntity) entity).role()).thenReturn(role);
        return entity;
    }

    /** A driver far from its spot stays while its own chunk is loaded, and its owner hears when it is gone. */
    @Test public void aRoleCountsByWhereItIsNow() throws Exception {
        var level = mock(Level.class);
        when(level.getFolderName()).thenReturn("world");
        var chunk = mock(BaseFullChunk.class);
        when(chunk.getProvider()).thenReturn(mock(LevelProvider.class));
        when(level.getChunkIfLoaded(50, 50)).thenReturn(chunk);
        var server = mock(Server.class);
        when(server.getLevelByName("world")).thenReturn(level);
        var plugin = mock(Plugin.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getName()).thenReturn("tokaTrain");
        var packs = mock(PackRegistry.class);
        NpcPack pack = NpcPackTest.parse(NpcPackTest.HEAD);
        var loaded = new PackRegistry.Loaded(pack, null, List.of(), Map.of());
        when(packs.variant(any(), any(), any())).thenReturn(loaded);
        when(packs.get("demo")).thenReturn(loaded);
        var owned = new Owned(packs, () -> java.time.ZoneOffset.UTC);
        var told = new ArrayList<String>();
        var warnings = new ArrayList<String>();
        owned.watch(plugin, (key, entity) -> told.add(key + " " + entity));
        String id = owned.put(plugin, "driver", "demo", new cn.nukkit.level.Location(0, 64, 0, 0, 0, level), null);
        var spawner = new Spawner(plugin, packs, mock(PlacementStore.class), mock(Texts.class), note -> warnings.add(note.key()), () -> dev.toka.npc.util.NameStyle.DEFAULT, owned);

        Entity driver = entity(new NpcEntity.Role(id, pack, null, "Driver", ""));
        when(((NpcEntity) driver).entity()).thenReturn(driver);
        when(driver.getLevel()).thenReturn(level);
        when(driver.getChunkX()).thenReturn(50);
        when(driver.getChunkZ()).thenReturn(50);
        var field = Spawner.class.getDeclaredField("live");
        field.setAccessible(true);
        ((Map<String, NpcEntity>) field.get(spawner)).put(id, (NpcEntity) driver);

        spawner.check();
        assertSame(driver, spawner.live(id));
        verify(driver, never()).close();
        assertTrue(told.isEmpty());

        // Within loaded chunks it is moved; in its seat it stays.
        var near = new cn.nukkit.level.Location(805, 64, 805, 90, 0, level);
        spawner.move(id, near);
        verify(driver).setPositionAndRotation(near, 90, 0, 90);
        driver.riding = mock(Entity.class);
        spawner.move(id, new cn.nukkit.level.Location(0, 64, 0, 0, 0, level));
        assertSame(driver, spawner.live(id));
        driver.riding = null;

        // To a chunk that is not loaded it goes, without loading that chunk.
        when(level.getChunkIfLoaded(50, 50)).thenReturn(null);
        spawner.move(id, new cn.nukkit.level.Location(0, 64, 0, 0, 0, level));
        verify(level, never()).getChunk(anyInt(), anyInt(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(driver).close();
        assertNull(spawner.live(id));
        assertEquals(List.of("driver null"), told);

        assertTrue(warnings.isEmpty());
        when(packs.get("demo")).thenReturn(null);
        spawner.check();
        spawner.check();
        assertEquals(List.of("log.packMissing"), warnings);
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
