package dev.toka.npc.place;

import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.look.Look;
import dev.toka.npc.pack.PackRegistry;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class OwnedTest {
    private final Owned owned;
    private final Plugin train = mock(Plugin.class);
    private final Location at;

    public OwnedTest() throws Exception {
        Path folder = Files.createTempDirectory("owned");
        Files.writeString(Files.createDirectories(folder.resolve("guard")).resolve("npc.yml"),
                "id: guard\nuuid: 99999999-9999-4999-8999-999999999999\nversion: 1.0.0\nformat: 1\nentity: cat\nname: Guard\nclick:\n  action: ab.one\n");
        var packs = new PackRegistry(folder, id -> null);
        packs.load(ZoneOffset.UTC, (id, note) -> fail(id + note.key()));
        owned = new Owned(packs, () -> ZoneOffset.UTC);
        when(train.getName()).thenReturn("tokaTrain");
        Level level = mock(Level.class);
        when(level.getFolderName()).thenReturn("world");
        at = new Location(1, 2, 3, 90, 0, level);
    }

    @Test public void theOwnerReplacesWhatAClickDoes() {
        String id = owned.put(train, "car-1", "guard", at, Map.of("name", "Mai", "buttons", List.of(Map.of("label", "Fare", "action", "train.fare"))));
        assertEquals("tokatrain:car-1", id);
        var pack = owned.resolve(owned.get(id)).pack();
        assertEquals("Mai", pack.name());
        assertNull(pack.click());
        assertEquals("train.fare", pack.buttons().get(0).action());
    }

    @Test public void refusesWhatItCannotUse() {
        assertThrows(IllegalArgumentException.class, () -> owned.put(train, "Bad Key", "guard", at, null));
        assertThrows(IllegalArgumentException.class, () -> owned.put(train, "a", "none", at, null));
        assertThrows(IllegalArgumentException.class, () -> owned.put(train, "a", "guard", at, Map.of("skin", "x.png")));
        assertThrows(IllegalArgumentException.class, () -> owned.put(train, "a", "guard", at, Map.of("buttons", "nonsense")));
    }

    @Test public void onlyTheOwnerIsToldAboutItsRoles() {
        var told = new java.util.ArrayList<String>();
        Plugin shop = mock(Plugin.class);
        when(shop.getName()).thenReturn("tokaShop");
        owned.watch(train, (key, entity) -> told.add(key + (entity == null ? " gone" : " here")));
        owned.watch(shop, (key, entity) -> fail());
        owned.tell("tokatrain:car-1", mock(cn.nukkit.entity.Entity.class));
        owned.tell("tokatrain:car-1", null);
        owned.tell("tokaportal:gate", null);
        owned.drop(train);
        owned.tell("tokatrain:car-1", null);
        assertEquals(List.of("car-1 here", "car-1 gone"), told);
    }

    @Test public void goesWithItsOwner() {
        owned.put(train, "a", "guard", at, null);
        assertEquals(List.of("tokatrain:a"), owned.drop(train));
        assertTrue(owned.all().isEmpty());
    }
}
