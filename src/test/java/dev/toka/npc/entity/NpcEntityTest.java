package dev.toka.npc.entity;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.Event;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.format.LevelProvider;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginManager;
import dev.toka.npc.look.LookResolver;
import dev.toka.npc.look.Species;
import dev.toka.npc.pack.NpcPackTest;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Builds the real entities on a stand-in world: what the core reads while it constructs them has to be there. */
public class NpcEntityTest {
    private final Server server = mock(Server.class);
    private final Level level = mock(Level.class);
    private final FullChunk chunk = mock(FullChunk.class);
    private final List<Event> events = new ArrayList<>();
    private Object before;

    @BeforeClass public static void blocks() { Block.init(); }

    @Before public void world() throws Exception {
        PluginManager plugins = mock(PluginManager.class);
        doAnswer(call -> events.add(call.getArgument(0))).when(plugins).callEvent(any());
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.isPrimaryThread()).thenReturn(true);
        LevelProvider provider = mock(LevelProvider.class);
        when(provider.getLevel()).thenReturn(level);
        when(level.getServer()).thenReturn(server);
        when(level.getChunk(anyInt(), anyInt(), anyBoolean())).thenReturn(null);
        level.isBeingConverted = true; // the stand-in has no tick list
        when(chunk.getProvider()).thenReturn(provider);
        when(chunk.getX()).thenReturn(7);
        when(chunk.getZ()).thenReturn(-3);
        before = instance(server);
    }

    @After public void restore() throws Exception { instance(before); }

    private static Object instance(Object value) throws ReflectiveOperationException {
        var field = Server.class.getDeclaredField("instance");
        field.setAccessible(true);
        Object old = field.get(null);
        field.set(null, value);
        return old;
    }

    private Entity build(String more) {
        var pack = NpcPackTest.parse(NpcPackTest.HEAD + more);
        var look = LookResolver.resolve(pack.appearance(), java.nio.file.Path.of("."), id -> null, note -> fail(note.toString()));
        return NpcEntity.create(chunk, new Vector3(120.5, 64, -33.5), 90, new NpcEntity.Role("demo-1", pack, look, pack.name(), "Talk")).entity();
    }

    private void behaves(Entity entity) {
        assertEquals("Demo", entity.getName());
        assertEquals(90, entity.yaw, 0);
        assertEquals("Talk", ((NpcEntity) entity).getInteractButtonText());
        assertFalse(entity.canSaveToStorage() || entity.canCollide());
        assertTrue(entity.hasCustomName());
        assertFalse(entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_HAS_COLLISION));
        assertFalse(entity.onUpdate(5));
        assertFalse(entity.justCreated);
        assertFalse(entity.setMotion(new Vector3(1, 1, 1)));
        entity.applyEntityCollision(entity);
        entity.kill();
        assertTrue(entity.isAlive());
        assertEquals(0, entity.motionX, 0);

        events.clear();
        assertFalse(entity.attack(new EntityDamageEvent(entity, EntityDamageEvent.DamageCause.LAVA, 5)));
        assertTrue(events.isEmpty());
        Player player = mock(Player.class);
        when(player.getInventory()).thenReturn(mock(PlayerInventory.class));
        assertFalse(entity.attack(new EntityDamageByEntityEvent(player, entity, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 5)));
        assertEquals(1, events.size());
        assertSame(entity, ((PlayerInteractEntityEvent) events.getFirst()).getEntity());
        entity.close();
        assertTrue(entity.closed);
    }

    @Test public void aPlayerRoleCanBeBuilt() {
        var entity = (HumanNpc) build("scale: 1.5");
        assertTrue(entity.getSkin().isValid());
        assertSame(entity.role().look().skin(), entity.getSkin());
        assertFalse(entity.namedTag.contains("Skin"));
        assertEquals(1.5, entity.getScale(), 0);
        assertTrue(entity.isNameTagAlwaysVisible());
        behaves(entity);
    }

    @Test public void aCreatureRoleCanBeBuilt() {
        var entity = (CreatureNpc) build("entity: cat\nvariant: 3\npose: sit\nbaby: true\nname-visible: look");
        assertEquals(Species.get("cat").networkId(), entity.getNetworkId());
        assertEquals(3, entity.getDataPropertyInt(Entity.DATA_VARIANT));
        assertTrue(entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING) && entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_TAMED)
                && entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_BABY));
        assertEquals(0.5, entity.getScale(), 0);
        assertEquals(0.35, entity.boundingBox.getMaxY() - entity.boundingBox.getMinY(), 0.001);
        assertFalse(entity.isNameTagAlwaysVisible());
        behaves(entity);
    }

    /** The core keeps a closed entity among the passengers, where it would be sent to everybody who sees the vehicle later. */
    @Test public void aRoleLeavesItsSeatBeforeItIsClosed() {
        for (boolean loaded : new boolean[]{true, false}) {
            when(level.isChunkLoaded(anyInt(), anyInt())).thenReturn(loaded);
            Entity vehicle = build("entity: pig"), driver = build("");
            assertTrue(vehicle.mountEntity(driver));
            driver.close();
            assertTrue(vehicle.passengers.isEmpty());
            assertNull(driver.riding);
        }
    }

    @Test public void aNameThatIsNeverShownIsNotSent() {
        assertEquals("", build("name-visible: never").getNameTag());
        assertEquals("", build("entity: cow\nname-visible: never").getNameTag());
        assertTrue(build("name-visible: never").hasCustomName());
    }
}
