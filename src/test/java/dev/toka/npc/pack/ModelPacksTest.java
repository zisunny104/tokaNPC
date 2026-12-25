package dev.toka.npc.pack;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;

public class ModelPacksTest {
    @Test public void findsOnlyModelsWithTheirResources() throws Exception {
        Path folder = Files.createTempDirectory("models");
        Path robot = Files.createDirectories(folder.resolve("robot").resolve("resource_pack"));
        Files.writeString(folder.resolve("robot").resolve("npc.yml"), "model: toka:robot\n");
        Files.writeString(robot.resolve("manifest.json"), "{}");
        Files.writeString(Files.createDirectories(folder.resolve("bare")).resolve("npc.yml"), "model: toka:bare\n");
        var found = ModelPacks.find(folder, folder.resolve("cache"), (pack, failure) -> fail(pack));
        Files.write(Files.createDirectories(folder.resolve("big5")).resolve("npc.yml"), new byte[]{'n', ':', ' ', (byte) 0xB3, (byte) 0xC2});
        assertEquals(1, ModelPacks.find(folder, folder.resolve("cache"), (pack, failure) -> fail(pack)).size());
        assertEquals(1, found.size());
        assertEquals("toka:robot", found.get(0).model());
        try (var zip = new ZipFile(found.get(0).resources().toFile())) {
            assertNotNull(zip.getEntry("manifest.json"));
        }
    }
}
