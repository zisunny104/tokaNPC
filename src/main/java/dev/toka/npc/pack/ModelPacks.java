package dev.toka.npc.pack;

import dev.toka.npc.util.YamlCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The models of installed role packs, looked for while the server is still loading plugins. */
public final class ModelPacks {
    /** @param resources the resource pack as a ZIP for the clients */
    public record Found(String pack, String model, Path resources) {}

    private ModelPacks() {}

    /**
     * Packs that name a model and bring a resource pack for it. Anything wrong with a pack is left to the ordinary loading,
     * which says so.
     */
    public static List<Found> find(Path folder, Path cache) throws IOException {
        var out = new ArrayList<Found>();
        if (!Files.isDirectory(folder)) return out;
        List<Path> packs;
        try (var files = Files.list(folder)) {
            packs = files.filter(path -> Files.isRegularFile(path.resolve(NpcPack.FILE))).sorted().toList();
        }
        for (Path pack : packs) {
            Path resources = pack.resolve("resource_pack");
            try {
                Map<?, ?> data = YamlCodec.read(Files.readString(pack.resolve(NpcPack.FILE)));
                if (data.get("model") instanceof String model && model.matches(NpcPack.MODEL_ID)
                        && Files.isRegularFile(resources.resolve("manifest.json")))
                    out.add(new Found(pack.getFileName().toString(), model, zip(resources, cache.resolve(pack.getFileName() + ".zip"))));
            } catch (RuntimeException unreadable) {
                // Reported when the pack is read.
            }
        }
        return out;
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
