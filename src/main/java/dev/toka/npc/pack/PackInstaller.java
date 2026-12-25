package dev.toka.npc.pack;

import dev.toka.npc.util.Note;
import dev.toka.npc.util.YamlCodec;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Installs the ZIP files of npcs/ into folders beside them. A pack that was edited on the server is never overwritten. */
public final class PackInstaller {
    private static final String STAMP = ".installed";
    private static final int MAX_ENTRIES = 1024, MAX_BYTES = 32 * 1024 * 1024;

    private PackInstaller() {}

    interface Mover { void move(Path from, Path to) throws IOException; }

    /**
     * Installs every ZIP; a refused one is reported and the others go on.
     *
     * @return the refused ones with the reasons, for the administrator
     */
    public static List<Note> installAll(Path npcs, BiConsumer<String, Note> warn) throws IOException {
        var failed = new ArrayList<Note>();
        Files.createDirectories(npcs);
        try (var files = Files.newDirectoryStream(npcs, "*.zip")) {
            for (Path file : files) {
                if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) continue;
                try (var input = Files.newInputStream(file)) {
                    install(npcs, input);
                } catch (IOException | RuntimeException refused) {
                    String name = file.getFileName().toString();
                    warn.accept(name, Note.of(refused));
                    failed.add(new Note("pack.failed", name, Note.of(refused)));
                }
            }
        }
        return failed;
    }

    static boolean install(Path npcs, InputStream input) throws IOException {
        return install(npcs, input, (from, to) -> Files.move(from, to, StandardCopyOption.ATOMIC_MOVE));
    }

    /** @return false when the same or a newer version is already there */
    static boolean install(Path npcs, InputStream input, Mover mover) throws IOException {
        Path stage = Files.createTempDirectory(npcs.toAbsolutePath().getParent(), ".install-");
        try {
            Path folder = unpack(input, stage);
            Path spec = folder.resolve(NpcPack.FILE);
            if (!Files.isRegularFile(spec)) throw new Note.Refused("err.zip.structure");
            var incoming = NpcPack.parse(YamlCodec.read(Files.readString(spec)), folder.getFileName().toString(), ZoneOffset.UTC).identity();
            Path target = npcs.resolve(incoming.id());
            if (Files.isSymbolicLink(target)) throw new Note.Refused("err.zip.link");
            refuseTakenUuid(npcs, target, incoming);
            Path previous = null;
            if (Files.exists(target)) {
                var current = identity(target);
                if (!current.uuid().equals(incoming.uuid())) throw new Note.Refused("err.zip.otherUuid", incoming.id());
                if (current.version().compareTo(incoming.version()) >= 0) return false;
                Path stamp = target.resolve(STAMP);
                if (!Files.isRegularFile(stamp, NOFOLLOW_LINKS) || !digest(target).equals(Files.readString(stamp)))
                    throw new Note.Refused("err.zip.edited", incoming.id());
                Path backups = Files.createDirectories(npcs.toAbsolutePath().getParent().resolve("pack-backups"));
                previous = Files.createTempDirectory(backups, incoming.id() + "-" + current.version() + "-").resolve(incoming.id());
            }
            Files.writeString(folder.resolve(STAMP), digest(folder), StandardOpenOption.CREATE_NEW);
            if (previous != null) mover.move(target, previous);
            try {
                mover.move(folder, target);
            } catch (IOException failed) {
                if (previous != null) Files.move(previous, target, StandardCopyOption.ATOMIC_MOVE);
                throw failed;
            }
            return true;
        } finally {
            try (var paths = Files.walk(stage)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static NpcPack.Identity identity(Path folder) throws IOException {
        return NpcPack.identity(YamlCodec.read(Files.readString(folder.resolve(NpcPack.FILE))), folder.getFileName().toString());
    }

    private static void refuseTakenUuid(Path npcs, Path target, NpcPack.Identity incoming) throws IOException {
        try (var folders = Files.newDirectoryStream(npcs, path -> Files.isDirectory(path))) {
            for (Path other : folders) {
                if (other.equals(target) || !Files.isRegularFile(other.resolve(NpcPack.FILE))) continue;
                NpcPack.Identity installed;
                try {
                    installed = identity(other);
                } catch (IOException | Note.Refused unreadable) {
                    continue; // it cannot be loaded either, so its UUID is not in use
                }
                if (installed.uuid().equals(incoming.uuid())) throw new Note.Refused("err.zip.uuidTaken", installed.id());
            }
        }
    }

    /** @return the single folder of the ZIP */
    private static Path unpack(InputStream input, Path stage) throws IOException {
        Path folder = null;
        int count = 0;
        long total = 0;
        byte[] buffer = new byte[16384];
        try (var zip = new ZipInputStream(input)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                String name = entry.getName();
                if (++count > MAX_ENTRIES) throw new Note.Refused("err.zip.size");
                if (!name.matches("[a-z][a-z0-9_-]{0,31}/[a-zA-Z0-9_./ -]*") || name.contains("..") || name.contains("//"))
                    throw new Note.Refused("err.zip.entry", name);
                if (folder == null) folder = stage.resolve(name.substring(0, name.indexOf('/')));
                Path target = stage.resolve(name).normalize();
                if (!target.startsWith(folder) || target.equals(folder.resolve(STAMP))) throw new Note.Refused("err.zip.structure");
                if (entry.isDirectory()) {
                    if (zip.read() != -1) throw new Note.Refused("err.zip.entry", name);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (var out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                    for (int read; (read = zip.read(buffer)) != -1; ) {
                        if ((total += read) > MAX_BYTES) throw new Note.Refused("err.zip.size");
                        out.write(buffer, 0, read);
                    }
                }
            }
        }
        if (folder == null) throw new Note.Refused("err.zip.structure");
        return folder;
    }

    static String digest(Path folder) throws IOException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new AssertionError(missing);
        }
        try (var files = Files.walk(folder)) {
            var ordered = files.sorted(Comparator.comparing(path -> relative(folder, path))).toList();
            for (Path path : ordered) {
                if (Files.isSymbolicLink(path)) throw new Note.Refused("err.zip.link");
                if (Files.isDirectory(path) || path.equals(folder.resolve(STAMP))) continue;
                sha.update(relative(folder, path).getBytes(StandardCharsets.UTF_8));
                sha.update((byte) 0);
                sha.update(ByteBuffer.allocate(8).putLong(Files.size(path)).array());
                try (var in = new DigestInputStream(Files.newInputStream(path), sha)) {
                    in.transferTo(OutputStream.nullOutputStream());
                }
            }
        }
        return HexFormat.of().formatHex(sha.digest());
    }

    private static String relative(Path folder, Path path) {
        return folder.relativize(path).toString().replace('\\', '/');
    }
}
