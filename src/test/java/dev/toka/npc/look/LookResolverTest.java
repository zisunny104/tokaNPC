package dev.toka.npc.look;

import cn.nukkit.entity.data.Skin;
import cn.nukkit.item.Item;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.util.Note;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.Mockito.mock;

public class LookResolverTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final List<Note> notes = new ArrayList<>();

    private String png(String name, int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) image.setRGB(x, y, 0xFF000000 | x * 7919 + y);
        ImageIO.write(image, "png", temporary.getRoot().toPath().resolve(name).toFile());
        return name;
    }

    private Skin load(String file, boolean slim) {
        notes.clear();
        Skin skin = SkinLoader.load(temporary.getRoot().toPath(), file, slim, notes::add);
        assertTrue(file, skin.isValid());
        return skin;
    }

    private void replaced(String file) {
        assertSame(file, SkinLoader.load(Path.of("."), "", false, note -> fail()), load(file, false));
        assertEquals(file, 1, notes.size());
    }

    @Test public void goodSkinsAreUsed() throws IOException {
        Skin small = load(png("small.png", 64, 64), false);
        assertTrue(notes.isEmpty());
        assertEquals(64, small.getSkinData().width);
        assertEquals("wide", small.getArmSize());
        Skin large = load(png("large.png", 128, 128), true);
        assertTrue(notes.isEmpty());
        assertEquals(128 * 128 * 4, large.getSkinData().data.length);
        assertEquals("slim", large.getArmSize());
        assertTrue(large.getSkinResourcePatch().contains("customSlim"));
    }

    @Test public void noSkinMeansTheBuiltInOneWithoutAWarning() {
        assertSame(load("", false), load("", false));
        assertTrue(notes.isEmpty());
        assertEquals("slim", load("", true).getArmSize());
        assertTrue(notes.isEmpty());
        assertTrue(SkinLoader.skin(SkinLoader.plain(), false).isValid());
    }

    @Test public void unusableSkinsAreReplacedWithOneWarning() throws IOException {
        Path folder = temporary.getRoot().toPath();
        Files.writeString(folder.resolve("text.png"), "not a picture");
        Files.write(folder.resolve("huge.png"), new byte[1024 * 1024 + 1]);
        byte[] cut = Files.readAllBytes(folder.resolve(png("cut.png", 64, 64)));
        Files.write(folder.resolve("cut.png"), java.util.Arrays.copyOf(cut, 60));
        for (String file : List.of("missing.png", "text.png", "huge.png", "cut.png", "../skin.png", png("odd.png", 63, 64), png("half.png", 64, 32), png("big.png", 256, 256)))
            replaced(file);
    }

    private Look look(String more) {
        notes.clear();
        return LookResolver.resolve(NpcPackTest.parse(NpcPackTest.HEAD + more).appearance(), temporary.getRoot().toPath(),
                id -> id.equals("minecraft:bread") ? mock(Item.class) : null, notes::add);
    }

    private List<String> keys() { return notes.stream().map(Note::key).toList(); }

    @Test public void everyCreatureHasANumberAndASize() {
        assertEquals(31, Species.names().size());
        for (String name : Species.names()) {
            Species species = Species.get(name);
            assertTrue(name, species.networkId() > 0 && species.width() > 0 && species.height() > 0);
            assertSame(species, look("entity: " + name).species());
            assertTrue(notes.isEmpty());
        }
        assertEquals("minecraft:villager_v2", cn.nukkit.network.protocol.AddEntityPacket.LEGACY_IDS.get(Species.get("villager").networkId()));
    }

    @Test public void otherEntitiesBecomeThePlayerWithOneWarning() {
        for (String name : List.of("npc", "zombie", "ender_dragon", "minecart", "salmon", "unicorn")) {
            Look look = look("entity: " + name + "\nbaby: true\nvariant: 3\n");
            assertNull(look.species());
            assertTrue(look.skin().isValid());
            assertEquals(List.of("warn.entity"), keys());
        }
    }

    @Test public void optionsThatDoNotFitAreIgnoredWithAWarning() {
        Look cat = look("entity: minecraft:cat\nvariant: 3\nsitting: true\nbaby: true\nscale: 2");
        assertTrue(notes.isEmpty());
        assertEquals(3, cat.variant());
        assertEquals(1, cat.shownScale(), 0);
        assertEquals(0, look("entity: cat\nvariant: 99").variant());
        assertEquals(List.of("warn.option"), keys());
        assertFalse(look("entity: cow\nsitting: true\nhand: minecraft:bread").sitting());
        assertEquals(List.of("warn.notUsed", "warn.option"), keys());
        Look player = look("hand: minecraft:bread\narmor: {head: minecraft:nothing, feet: minecraft:bread}");
        assertNotNull(player.hand());
        assertEquals(java.util.Set.of(3), player.armor().keySet());
        assertEquals(List.of("warn.option"), keys());
    }
}
