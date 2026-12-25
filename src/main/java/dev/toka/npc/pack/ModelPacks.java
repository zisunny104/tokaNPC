package dev.toka.npc.pack;

import dev.toka.npc.util.YamlCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The models of installed role packs, looked for while the server is still loading plugins. */
public final class ModelPacks {
    private static final String RESOURCES = "resource_pack";

    /**
     * @param resources   the resource pack as a ZIP for the clients
     * @param fingerprint of the files in it, see {@link #fingerprint}
     */
    public record Found(String pack, String model, Path resources, String fingerprint) {}

    private ModelPacks() {}

    /**
     * Packs that name a model and bring a resource pack for it. Anything wrong with npc.yml is left to the ordinary loading,
     * which says so.
     *
     * @param failed receives the packs whose resource pack cannot be read; the others go on
     */
    public static List<Found> find(Path folder, Path cache, BiConsumer<String, Exception> failed) throws IOException {
        var out = new ArrayList<Found>();
        if (!Files.isDirectory(folder)) return out;
        List<Path> packs;
        try (var files = Files.list(folder)) {
            packs = files.filter(path -> Files.isRegularFile(path.resolve(NpcPack.FILE))).sorted().toList();
        }
        for (Path pack : packs) {
            Path resources = pack.resolve(RESOURCES);
            String id = pack.getFileName().toString();
            Map<?, ?> data;
            try {
                data = YamlCodec.read(Files.readString(pack.resolve(NpcPack.FILE)));
            } catch (IOException | RuntimeException unreadable) {
                continue; // Reported when the pack is read.
            }
            if (!(data.get("model") instanceof String model) || !model.matches(NpcPack.MODEL_ID)
                    || !Files.isRegularFile(resources.resolve("manifest.json"))) continue;
            try {
                String fingerprint = fingerprint(pack);
                out.add(new Found(id, model, zip(resources, cache.resolve(id + ".zip")), fingerprint));
            } catch (IOException | RuntimeException unreadable) {
                failed.accept(id, unreadable);
            }
        }
        return out;
    }

    /** Something that changes with the content of the resource pack of a role pack; empty when it has none. */
    public static String fingerprint(Path pack) {
        Path resources = pack.resolve(RESOURCES);
        if (!Files.isRegularFile(resources.resolve("manifest.json"))) return "";
        try {
            return PackInstaller.digest(resources);
        } catch (IOException | RuntimeException unreadable) {
            return "unreadable";
        }
    }

    private static Path zip(Path folder, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try (var out = new ZipOutputStream(Files.newOutputStream(target)); var files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                var entry = new ZipEntry(folder.relativize(file).toString().replace('\\', '/'));
                // The same content must give the same file, or clients download it again after every start.
                entry.setTime(0);
                out.putNextEntry(entry);
                Files.copy(file, out);
                out.closeEntry();
            }
        }
        return target;
    }
}
