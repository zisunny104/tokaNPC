package dev.toka.npc.place;

import dev.toka.npc.util.Note;
import dev.toka.npc.util.Schedule;
import dev.toka.npc.util.YamlCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;

/** npcs.yml: where the roles stand. A file that was changed by hand is never overwritten; it has to be read again first. */
public final class PlacementStore {
    static final int FORMAT = 1;
    private static final List<String> FIELDS = List.of("pack", "pack-uuid", "world", "x", "y", "z", "yaw", "hidden", "name", "when");

    private final Path file;
    private final Map<String, Placement> placed = new TreeMap<>();
    /** The text this object last read or wrote; null when there was no file. */
    private String source;
    /** Why the file could not be read the last time, with the text that was in it; null after it was read. */
    private Note broken;
    private String brokenText;

    public PlacementStore(Path file) { this.file = file; }

    /** Lower case only: the client crashes on a command list with a capital letter. */
    public static boolean validId(String id) { return id != null && id.matches("[a-z0-9][a-z0-9-]{0,39}"); }

    /** Reads the file; when it is broken this throws and what was in memory stays. */
    public void load(ZoneId zone, BiConsumer<String, Note> warn) {
        String text = read();
        try {
            load(text, zone, warn);
            broken = null;
            brokenText = null;
        } catch (Note.Refused refused) {
            broken = refused.note();
            brokenText = text;
            throw refused;
        }
    }

    /** What is wrong in the file since it was last read, or null. Until it is corrected and read again, nothing can be saved. */
    public Note broken() { return broken; }

    private void load(String text, ZoneId zone, BiConsumer<String, Note> warn) {
        var next = new TreeMap<String, Placement>();
        if (text != null && !text.isBlank()) {
            Map<?, ?> root = YamlCodec.read(text);
            if (!String.valueOf(root.get("format")).equals(String.valueOf(FORMAT))) throw new Note.Refused("err.file.format", root.get("format"));
            if (root.get("npcs") != null) {
                if (!(root.get("npcs") instanceof Map<?, ?> rows)) throw new Note.Refused("err.file.row", "npcs");
                rows.forEach((id, row) -> next.put(String.valueOf(id), placement(String.valueOf(id), row, zone, warn)));
            }
        }
        placed.clear();
        placed.putAll(next);
        source = text;
    }

    private static Placement placement(String id, Object value, ZoneId zone, BiConsumer<String, Note> warn) {
        if (!validId(id) || !(value instanceof Map<?, ?> row)) throw new Note.Refused("err.file.row", id);
        for (String field : List.of("pack", "world"))
            if (!(row.get(field) instanceof String text) || text.isBlank()) throw new Note.Refused("err.file.row", id + "." + field);
        UUID uuid;
        try {
            uuid = UUID.fromString(String.valueOf(row.get("pack-uuid")));
        } catch (IllegalArgumentException wrong) {
            throw new Note.Refused("err.file.row", id + ".pack-uuid");
        }
        var rule = new LinkedHashMap<String, Object>();
        Schedule when = null;
        try {
            if (row.get("when") instanceof Map<?, ?> written) written.forEach((key, item) -> rule.put(String.valueOf(key), item));
            when = Schedule.parse(row.get("when"), zone);
        } catch (IllegalArgumentException wrong) {
            warn.accept(id, new Note("warn.when", wrong.getMessage()));
            if (rule.isEmpty()) rule.put("from", row.get("when"));
        }
        var extra = new LinkedHashMap<String, Object>();
        row.forEach((key, item) -> { if (!FIELDS.contains(String.valueOf(key))) extra.put(String.valueOf(key), item); });
        return new Placement(id, (String) row.get("pack"), uuid, (String) row.get("world"), number(row, "x", id), number(row, "y", id),
                number(row, "z", id), row.get("yaw") == null ? 0 : (float) number(row, "yaw", id), Boolean.TRUE.equals(row.get("hidden")),
                row.get("name") == null ? "" : String.valueOf(row.get("name")), when, rule, extra);
    }

    private static double number(Map<?, ?> row, String field, String id) {
        if (!(row.get(field) instanceof Number number) || !Double.isFinite(number.doubleValue())) throw new Note.Refused("err.file.row", id + "." + field);
        return number.doubleValue();
    }

    private String read() {
        try {
            return Files.exists(file) ? Files.readString(file) : null;
        } catch (IOException failure) {
            throw new Note.Refused("err.file.read", failure.getMessage());
        }
    }

    public Collection<Placement> all() { return List.copyOf(placed.values()); }

    public List<String> ids() { return List.copyOf(placed.keySet()); }

    public Placement get(String id) { return id == null ? null : placed.get(id); }

    /** A free ID made from the pack: baker-1, baker-2 and so on. */
    public String nextId(String pack) {
        String stem = pack.replace('_', '-');
        for (int number = 1; ; number++) if (!placed.containsKey(stem + "-" + number)) return stem + "-" + number;
    }

    public void put(Placement placement) {
        if (!validId(placement.id())) throw new Note.Refused("err.id", placement.id());
        change(() -> placed.put(placement.id(), placement));
    }

    public boolean remove(String id) {
        if (!placed.containsKey(id)) return false;
        change(() -> placed.remove(id));
        return true;
    }

    private void change(Runnable change) {
        var before = new TreeMap<>(placed);
        try {
            change.run();
            save();
        } catch (RuntimeException failure) {
            placed.clear();
            placed.putAll(before);
            throw failure;
        }
    }

    private void save() {
        var rows = new LinkedHashMap<String, Object>();
        for (Placement one : new ArrayList<>(placed.values())) {
            var row = new LinkedHashMap<String, Object>();
            row.put("pack", one.pack());
            row.put("pack-uuid", one.packUuid().toString());
            row.put("world", one.world());
            row.put("x", one.x());
            row.put("y", one.y());
            row.put("z", one.z());
            row.put("yaw", (double) one.yaw());
            row.put("hidden", one.hidden());
            row.put("name", one.name());
            row.put("when", new LinkedHashMap<>(one.whenText()));
            row.putAll(one.extra());
            rows.put(one.id(), row);
        }
        var root = new LinkedHashMap<String, Object>();
        root.put("format", FORMAT);
        root.put("npcs", rows);
        String text = YamlCodec.write(root);
        Path temporary = null;
        try {
            Path target = file.toAbsolutePath();
            Files.createDirectories(target.getParent());
            temporary = Files.createTempFile(target.getParent(), "npcs-", ".tmp");
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            String present = read();
            if (!Objects.equals(source, present)) {
                if (broken != null && Objects.equals(brokenText, present)) throw new Note.Refused("err.file.broken", broken);
                throw new Note.Refused("err.file.changed");
            }
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException plain) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            source = text;
        } catch (IOException failure) {
            throw new Note.Refused("err.file.write", failure.getMessage());
        } finally {
            if (temporary != null) try {
                Files.deleteIfExists(temporary);
            } catch (IOException leftOver) { /* a stray .tmp file does no harm */ }
        }
    }
}
