package dev.toka.npc;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One role pack as written in npc.yml. A wrong identity, name or button refuses the pack; a wrong appearance option only
 * leaves a note and takes its default.
 */
record NpcPack(Identity identity, String name, Appearance appearance, NameMode nameMode, boolean looksAtPlayer,
               List<String> greeting, String useText, List<Button> buttons, List<Note> notes) {
    static final String FILE = "npc.yml";
    static final int FORMAT = 1, MAX_BUTTONS = 16, MAX_DEPTH = 3;
    private static final Set<String> FIELDS = Set.of("id", "uuid", "version", "format", "name", "entity", "skin", "arms", "hand",
            "armor", "baby", "variant", "color", "sitting", "scale", "name-visible", "look-at-player", "greeting", "use-text", "buttons");
    private static final Set<String> BUTTON_FIELDS = Set.of("label", "icon", "action", "args", "buttons", "require", "reply", "text", "permission", "when");
    static final List<String> ARMOR = List.of("head", "chest", "legs", "feet");

    enum NameMode { ALWAYS, LOOK, NEVER }

    record Version(int major, int minor, int patch) implements Comparable<Version> {
        static Version parse(Object value) {
            String text = String.valueOf(value);
            if (!text.matches("\\d{1,6}(\\.\\d{1,6}){2}")) throw new Note.Refused("err.pack.version", text);
            int[] part = Arrays.stream(text.split("\\.")).mapToInt(Integer::parseInt).toArray();
            return new Version(part[0], part[1], part[2]);
        }

        @Override public int compareTo(Version other) {
            return Arrays.compare(new int[]{major, minor, patch}, new int[]{other.major, other.minor, other.patch});
        }

        @Override public String toString() { return major + "." + minor + "." + patch; }
    }

    record Identity(String id, UUID uuid, Version version) {}

    /** The appearance as written; {@link Looks} decides what can be shown. */
    record Appearance(String entity, String skin, boolean slim, String hand, Map<String, String> armor,
                      boolean baby, int variant, int color, boolean sitting, float scale) {}

    record Require(String id, Map<String, String> args) {}

    /**
     * One of action, buttons and text is filled.
     * @param hidden why the button is never shown, or null
     */
    record Button(String label, String icon, String action, Map<String, String> args, List<Button> buttons, List<String> text,
                  List<Require> require, List<String> reply, String permission, Schedule when, Note hidden) {}

    String id() { return identity.id(); }

    static Identity identity(Map<?, ?> data, String folder) {
        for (String field : List.of("id", "uuid", "version", "format"))
            if (data.get(field) == null) throw new Note.Refused("err.pack.missing", field);
        String id = String.valueOf(data.get("id"));
        if (!id.matches("[a-z][a-z0-9_-]{0,31}") || !id.equals(folder)) throw new Note.Refused("err.pack.id", id);
        if (!String.valueOf(data.get("format")).equals(String.valueOf(FORMAT))) throw new Note.Refused("err.pack.format", data.get("format"));
        String text = String.valueOf(data.get("uuid"));
        UUID uuid;
        try {
            uuid = UUID.fromString(text);
        } catch (IllegalArgumentException wrong) {
            throw new Note.Refused("err.pack.uuid", text);
        }
        if (!uuid.toString().equalsIgnoreCase(text)) throw new Note.Refused("err.pack.uuid", text);
        return new Identity(id, uuid, Version.parse(data.get("version")));
    }

    /**
     * @param folder the name of the folder, which must be the ID
     * @param zone   the zone of time rules that name none
     */
    static NpcPack parse(Map<?, ?> data, String folder, ZoneId zone) {
        Identity identity = identity(data, folder);
        if (!(data.get("name") instanceof String name) || name.isBlank() || name.codePointCount(0, name.length()) > 48
                || name.chars().anyMatch(Character::isISOControl)) throw new Note.Refused("err.pack.name");
        var notes = new ArrayList<Note>();
        for (Object key : data.keySet())
            if (!FIELDS.contains(String.valueOf(key))) notes.add(new Note("warn.unknownField", key));
        var read = new Options(data, notes);
        var armor = new LinkedHashMap<String, String>();
        if (data.get("armor") instanceof Map<?, ?> worn) worn.forEach((slot, item) -> {
            if (ARMOR.contains(String.valueOf(slot)) && item != null) armor.put(String.valueOf(slot), String.valueOf(item));
            else notes.add(new Note("warn.option", "armor." + slot, item));
        });
        else if (data.get("armor") != null) notes.add(new Note("warn.option", "armor", data.get("armor")));
        var appearance = new Appearance(read.text("entity", "player").toLowerCase(Locale.ROOT).replace("minecraft:", ""), read.text("skin", ""),
                read.choice("arms", "wide", "slim").equals("slim"), read.text("hand", ""), Collections.unmodifiableMap(armor),
                read.bool("baby", false), read.whole("variant"), read.whole("color"), read.bool("sitting", false), read.scale());
        var mode = NameMode.valueOf(read.choice("name-visible", "always", "look", "never").toUpperCase(Locale.ROOT));
        return new NpcPack(identity, name, appearance, mode, read.bool("look-at-player", true), lines(data.get("greeting"), "greeting"),
                read.text("use-text", ""), buttons(data.get("buttons"), "", 1, zone), List.copyOf(notes));
    }

    /** Appearance options: a wrong value leaves a note and the default. */
    private record Options(Map<?, ?> data, List<Note> notes) {
        private <T> T wrong(String key, T fallback) {
            notes.add(new Note("warn.option", key, data.get(key)));
            return fallback;
        }

        String text(String key, String fallback) {
            Object value = data.get(key);
            if (value == null) return fallback;
            return value instanceof String text && !text.isBlank() ? text.strip() : wrong(key, fallback);
        }

        /** The first choice is the default. */
        String choice(String key, String... choices) {
            String value = text(key, choices[0]);
            return List.of(choices).contains(value) ? value : wrong(key, choices[0]);
        }

        boolean bool(String key, boolean fallback) {
            Object value = data.get(key);
            if (value == null) return fallback;
            return value instanceof Boolean flag ? flag : wrong(key, fallback);
        }

        int whole(String key) {
            Object value = data.get(key);
            if (value == null) return 0;
            return value instanceof Integer number && number >= 0 ? number : wrong(key, 0);
        }

        float scale() {
            Object value = data.get("scale");
            if (value == null) return 1;
            return value instanceof Number number && number.doubleValue() >= 0.25 && number.doubleValue() <= 3 ? number.floatValue() : wrong("scale", 1f);
        }
    }

    private static List<String> lines(Object value, String field) {
        if (value == null) return List.of();
        var out = new ArrayList<String>();
        for (Object line : value instanceof List<?> many ? many : List.of(value)) {
            if (line == null || line instanceof Map || line instanceof List) throw new Note.Refused("err.pack.text", field);
            if (!String.valueOf(line).isBlank()) out.add(String.valueOf(line));
        }
        return List.copyOf(out);
    }

    /** A pack with a button that cannot be read is refused; one with a restriction this version does not know is kept but hidden. */
    private static List<Button> buttons(Object value, String path, int depth, ZoneId zone) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> rows) || rows.size() > MAX_BUTTONS) throw new Note.Refused("err.pack.buttons", MAX_BUTTONS);
        if (depth > MAX_DEPTH) throw new Note.Refused("err.pack.depth", MAX_DEPTH);
        var out = new ArrayList<Button>();
        for (int i = 0; i < rows.size(); i++) out.add(button(rows.get(i), path + (i + 1), depth, zone));
        return List.copyOf(out);
    }

    private static Button button(Object value, String at, int depth, ZoneId zone) {
        if (!(value instanceof Map<?, ?> row)) throw new Note.Refused("err.pack.button", at, "-");
        Note hidden = null;
        for (Object key : row.keySet())
            if (!BUTTON_FIELDS.contains(String.valueOf(key))) hidden = new Note("hidden.field", key);
        String label = string(row, "label", at), action = string(row, "action", at);
        if (label.isBlank()) throw new Note.Refused("err.pack.button", at, "label");
        List<String> text = lines(row.get("text"), at + " text");
        List<Button> children = buttons(row.get("buttons"), at + ".", depth + 1, zone);
        int kinds = (action.isEmpty() ? 0 : 1) + (text.isEmpty() ? 0 : 1) + (children.isEmpty() ? 0 : 1);
        if (kinds > 1) throw new Note.Refused("err.pack.kind", at);
        if (kinds == 0) {
            // With an unknown field this may be a kind of button that a newer version knows.
            if (hidden == null) throw new Note.Refused("err.pack.kind", at);
        } else if (!action.isEmpty() && !action.matches(Actions.ID)) throw new Note.Refused("err.pack.button", at, "action");
        var require = new ArrayList<Require>();
        if (row.get("require") != null) {
            if (!(row.get("require") instanceof List<?> conditions)) throw new Note.Refused("err.pack.button", at, "require");
            for (Object condition : conditions) {
                if (!(condition instanceof Map<?, ?> one) || !(one.get("id") instanceof String id) || !id.matches(Actions.ID))
                    throw new Note.Refused("err.pack.button", at, "require");
                for (Object key : one.keySet())
                    if (!Set.of("id", "args").contains(String.valueOf(key))) hidden = new Note("hidden.field", "require." + key);
                require.add(new Require(id, args(one.get("args"), at)));
            }
        }
        Schedule when = Schedule.ALWAYS;
        if (row.get("when") instanceof Map<?, ?> rule && !rule.keySet().stream().allMatch(key -> Schedule.FIELDS.contains(String.valueOf(key)))) hidden = new Note("hidden.field", "when");
        else try {
            when = Schedule.parse(row.get("when"), zone);
        } catch (IllegalArgumentException wrong) {
            throw new Note.Refused("err.pack.when", at, wrong.getMessage());
        }
        return new Button(label, string(row, "icon", at), action, args(row.get("args"), at), children, text, List.copyOf(require),
                lines(row.get("reply"), at + " reply"), string(row, "permission", at), when, hidden);
    }

    private static String string(Map<?, ?> row, String key, String at) {
        Object value = row.get(key);
        if (value == null) return "";
        if (!(value instanceof String text)) throw new Note.Refused("err.pack.button", at, key);
        return text.strip();
    }

    private static Map<String, String> args(Object value, String at) {
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> data)) throw new Note.Refused("err.pack.button", at, "args");
        var out = new LinkedHashMap<String, String>();
        data.forEach((key, item) -> {
            String name = String.valueOf(key);
            if (name.startsWith("npc.") || item == null || item instanceof Map || item instanceof List)
                throw new Note.Refused("err.pack.button", at, "args." + name);
            out.put(name, String.valueOf(item));
        });
        return Collections.unmodifiableMap(out);
    }
}
