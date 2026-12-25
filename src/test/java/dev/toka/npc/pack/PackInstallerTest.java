package dev.toka.npc.pack;

import dev.toka.npc.util.Note;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class PackInstallerTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final UUID uuid = UUID.randomUUID();
    private Path root, npcs;

    @Before public void folders() throws IOException {
        root = temporary.getRoot().toPath();
        npcs = Files.createDirectories(root.resolve("npcs"));
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] spec(String id, UUID uuid, String version) {
        return ("id: " + id + "\nuuid: " + uuid + "\nversion: " + version + "\nformat: 1\nname: Demo\n").getBytes(StandardCharsets.UTF_8);
    }

    private boolean install(String id, UUID uuid, String version) throws IOException {
        return PackInstaller.install(npcs, new ByteArrayInputStream(zip(Map.of(id + "/npc.yml", spec(id, uuid, version)))));
    }

    private void refused(String key, Map<String, byte[]> files) {
        var refused = assertThrows(Note.Refused.class, () -> PackInstaller.install(npcs, new ByteArrayInputStream(zip(files))));
        assertEquals(key, refused.note().key());
    }

    private String installed() throws IOException { return Files.readString(npcs.resolve("demo/npc.yml")); }

    private void nothingLeftBehind() throws IOException {
        try (var files = Files.list(root)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().startsWith(".install-")));
        }
    }

    /** Such as a file saved as Big5: it must not keep every other pack from being installed. */
    @Test public void anUnreadablePackBesideDoesNotBlockTheOthers() throws IOException {
        Files.write(Files.createDirectories(npcs.resolve("broken")).resolve("npc.yml"), new byte[]{'n', ':', ' ', (byte) 0xB3, (byte) 0xC2});
        assertTrue(install("demo", uuid, "1.0.0"));
    }

    @Test public void newPacksAndUpdatesAreInstalledWithABackup() throws IOException {
        assertTrue(install("demo", uuid, "1.9.0"));
        assertTrue(Files.isRegularFile(npcs.resolve("demo/.installed")));
        assertTrue(install("demo", uuid, "1.10.0"));
        assertTrue(installed().contains("1.10.0"));
        try (var files = Files.walk(root.resolve("pack-backups"))) {
            Path kept = files.filter(path -> path.endsWith("npc.yml")).findFirst().orElseThrow();
            assertTrue(Files.readString(kept).contains("1.9.0"));
        }
        assertFalse(install("demo", uuid, "1.10.0"));
        assertFalse(install("demo", uuid, "1.2.0"));
        assertTrue(installed().contains("1.10.0"));
        nothingLeftBehind();
    }

    @Test public void anEditedPackIsKept() throws IOException {
        install("demo", uuid, "1.0.0");
        Files.writeString(npcs.resolve("demo/npc.yml"), installed() + "# mine\n");
        var refused = assertThrows(Note.Refused.class, () -> install("demo", uuid, "2.0.0"));
        assertEquals("err.zip.edited", refused.note().key());
        assertTrue(installed().endsWith("# mine\n"));
    }

    @Test public void anIdAndAUuidBelongTogether() throws IOException {
        install("demo", uuid, "1.0.0");
        refused("err.zip.otherUuid", Map.of("demo/npc.yml", spec("demo", UUID.randomUUID(), "2.0.0")));
        refused("err.zip.uuidTaken", Map.of("other/npc.yml", spec("other", uuid, "1.0.0")));
        assertFalse(Files.exists(npcs.resolve("other")));
    }

    @Test public void unsafeOrWrongArchivesAreRefused() throws IOException {
        byte[] good = spec("demo", uuid, "1.0.0");
        refused("err.zip.entry", Map.of("demo/../../npc.yml", good));
        refused("err.zip.entry", Map.of("/demo/npc.yml", good));
        refused("err.zip.entry", Map.of("npc.yml", good));
        refused("err.zip.structure", Map.of("demo/other.yml", good));
        refused("err.zip.structure", Map.of("demo/npc.yml", good, "demo/.installed", good));
        refused("err.zip.structure", Map.of("demo/npc.yml", good, "second/npc.yml", good));
        refused("err.zip.structure", Map.of());
        refused("err.pack.id", Map.of("other/npc.yml", good));
        var many = new LinkedHashMap<String, byte[]>();
        for (int i = 0; i <= 1024; i++) many.put("demo/" + i, new byte[0]);
        refused("err.zip.size", many);
        refused("err.zip.size", Map.of("demo/big", new byte[32 * 1024 * 1024 + 1]));
        nothingLeftBehind();
        try (var files = Files.list(npcs)) {
            assertEquals(0, files.count());
        }
    }

    @Test public void aFailedUpdateLeavesTheOldPack() throws IOException {
        install("demo", uuid, "1.0.0");
        byte[] next = zip(Map.of("demo/npc.yml", spec("demo", uuid, "2.0.0")));
        assertThrows(IOException.class, () -> PackInstaller.install(npcs, new ByteArrayInputStream(next), (from, to) -> {
            if (to.equals(npcs.resolve("demo"))) throw new IOException("disk full");
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        }));
        assertTrue(installed().contains("1.0.0"));
        assertTrue(install("demo", uuid, "2.0.0"));
    }

    @Test public void oneBadArchiveDoesNotStopTheOthers() throws IOException {
        Files.write(npcs.resolve("a.zip"), new byte[]{1, 2, 3});
        Files.write(npcs.resolve("b.zip"), zip(Map.of("demo/npc.yml", spec("demo", uuid, "1.0.0"))));
        List<String> warnings = new ArrayList<>();
        var failed = PackInstaller.installAll(npcs, (file, note) -> warnings.add(file));
        assertEquals(1, failed.size());
        assertEquals(List.of("a.zip"), warnings);
        assertTrue(installed().contains("1.0.0"));
    }
}
