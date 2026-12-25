package dev.toka.npc.pack;

import dev.toka.npc.look.Animations;
import dev.toka.npc.look.Appearance;
import dev.toka.npc.util.NameStyle;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.Schedule;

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
 *
 * @param click the one action a click runs; null when the role has buttons or only talks
 */
public record NpcPack(Identity identity, String title, String name, Appearance appearance, NameMode nameMode, boolean looksAtPlayer,
                      List<String> greeting, String useText, Button click, List<Button> buttons, List<Reaction> reactions, List<Pose> poses, String model,
                      List<Note> notes) {
    static final String FILE = "npc.yml";
    /** The form of the IDs of actions and conditions. */
    public static final String CALL_ID = "[a-z][a-z0-9]{1,15}\\.[a-z][a-z0-9_]{1,31}";
    static final int FORMAT = 1, MAX_BUTTONS = 16, MAX_DEPTH = 3;
    private static final Set<String> FIELDS = Set.of("id", "uuid", "version", "format", "title", "name", "entity", "skin", "arms", "hand",
            "armor", "baby", "variant", "color", "pose", "scale", "name-visible", "look-at-player", "greeting", "use-text", "click", "buttons", "reactions", "model");
    private static final Set<String> REACTION_FIELDS = Set.of("on", "play", "sound", "say", "cooldown", "chance", "when", "require", "permission");
    /** The identifier of a custom entity, such as toka:robot. */
    public static final String MODEL_ID = "(?!minecraft:)[a-z][a-z0-9_]{0,31}:[a-z][a-z0-9_]{0,31}";
    /** An event of another plugin, such as train.arrive. */
    public static final String EVENT = "[a-z][a-z0-9]{1,15}\\.[a-z][a-z0-9_]{1,31}";
    private static final Set<String> BUTTON_FIELDS = Set.of("label", "icon", "action", "args", "buttons", "require", "reply", "text", "permission", "when");

    public enum NameMode { ALWAYS, LOOK, NEVER }

    public record Version(int major, int minor, int patch) implements Comparable<Version> {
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

    public record Identity(String id, UUID uuid, Version version) {}

    public record Require(String id, Map<String, String> args) {}

    /**
     * One of action, buttons and text is filled.
     *
     * @param reply  what the role says for a result of the action, by its code; what is missing comes from the language file
     * @param hidden why the button is never shown, or null
     */
    public record Button(String label, String icon, String action, Map<String, String> args, List<Button> buttons, List<String> text,
                         List<Require> require, Map<String, List<String>> reply, String permission, Schedule when, Note hidden) {}

    /**
     * Something the role does on its own, to the player who caused it. Of the reactions to the same thing only the first
     * that applies happens.
     *
     * @param on       near (a player walks up), click, idle (now and then, to nobody), success or refused (how an action
     *                 ended), or an event of another plugin such as train.arrive
     * @param play     wave, clap, swing, spin (walks a small circle) or empty
     * @param sound    a sound of the game such as mob.cat.meow, or empty
     * @param cooldown seconds before the same player causes it again; for idle, the usual pause
     * @param chance   percent of the times it happens; the cooldown starts either way
     * @param row      its number in the file, from 1
     */
    public record Reaction(String on, String play, String sound, List<String> say, int cooldown, int chance, Schedule when,
                           List<Require> require, String permission, int row) {}

    private static boolean shows(String text) {
        return !text.isBlank() && text.codePointCount(0, text.length()) <= 48 && text.chars().noneMatch(Character::isISOControl);
    }

    /** A way the role keeps itself: stand, sit, sneak or sleep, at the times of the rule. */
    public record Pose(String name, Schedule when) {}

    public String id() { return identity.id(); }

    /**
     * How the role is shown above its head and in chat, like a player with a title.
     *
     * @param renamed the name its placement gives, or empty for the name of the pack
     */
    public String display(String renamed, NameStyle style) {
        return style.compose(title, renamed.isEmpty() ? name : renamed);
    }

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
        if (!(data.get("name") instanceof String name) || !shows(name)) throw new Note.Refused("err.pack.name");
        String title = data.get("title") == null ? "" : String.valueOf(data.get("title")).strip();
        if (!title.isEmpty() && !shows(title)) throw new Note.Refused("err.pack.name");
        var notes = new ArrayList<Note>();
        for (Object key : data.keySet())
            if (!FIELDS.contains(String.valueOf(key))) notes.add(new Note("warn.unknownField", key));
        var read = new Options(data, notes);
        var armor = new LinkedHashMap<String, String>();
        if (data.get("armor") instanceof Map<?, ?> worn) worn.forEach((slot, item) -> {
            if (Appearance.ARMOR.contains(String.valueOf(slot)) && item != null) armor.put(String.valueOf(slot), String.valueOf(item));
            else notes.add(new Note("warn.option", "armor." + slot, item));
        });
        else if (data.get("armor") != null) notes.add(new Note("warn.option", "armor", data.get("armor")));
        String model = read.text("model", "");
        if (!model.isEmpty() && !model.matches(MODEL_ID)) {
            notes.add(new Note("warn.option", "model", model));
            model = "";
        }
        var poses = poses(data.get("pose"), zone, notes);
        var appearance = new Appearance(read.text("entity", "player").toLowerCase(Locale.ROOT).replace("minecraft:", ""), read.text("skin", ""),
                read.choice("arms", "wide", "slim").equals("slim"), read.text("hand", ""), Collections.unmodifiableMap(armor),
                read.bool("baby", false), read.whole("variant"), read.whole("color"), !poses.isEmpty() && poses.get(0).name().equals("sit") && poses.get(0).when() == Schedule.ALWAYS, read.scale());
        var mode = NameMode.valueOf(read.choice("name-visible", "always", "look", "never").toUpperCase(Locale.ROOT));
        Button click = data.get("click") == null ? null : click(data.get("click"), name, zone);
        var buttons = buttons(data.get("buttons"), "", 1, zone);
        if (click != null && !buttons.isEmpty()) throw new Note.Refused("err.pack.click");
        var reactions = reactions(data.get("reactions"), appearance.entity().equals("player"), zone, notes);
        return new NpcPack(identity, title, name, appearance, mode, read.bool("look-at-player", true), lines(data.get("greeting"), "greeting"),
                read.text("use-text", ""), click, buttons, reactions, poses, model, List.copyOf(notes));
    }

    /** One name, or a list of which the first whose time it is counts. A pose that cannot be read is left out with a note. */
    private static List<Pose> poses(Object value, ZoneId zone, List<Note> notes) {
        if (value == null) return List.of();
        var out = new ArrayList<Pose>();
        for (Object row : value instanceof List<?> many ? many : List.of(value)) {
            Map<?, ?> one = row instanceof Map<?, ?> map ? map : null;
            Object name = one == null ? row : one.get("name");
            try {
                if (!(name instanceof String text) || !text.matches("stand|sit|sneak|sleep")
                        || one != null && !one.keySet().stream().allMatch(key -> Set.of("name", "when").contains(String.valueOf(key))))
                    throw new IllegalArgumentException();
                out.add(new Pose(text, Schedule.parse(one == null ? null : one.get("when"), zone)));
            } catch (IllegalArgumentException wrong) {
                notes.add(new Note("warn.option", "pose", row));
            }
        }
        return List.copyOf(out);
    }

    /** A reaction that cannot be read is left out with a note; it is decoration and never refuses the pack. */
    private static List<Reaction> reactions(Object value, boolean human, ZoneId zone, List<Note> notes) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> rows)) {
            notes.add(new Note("warn.option", "reactions", value));
            return List.of();
        }
        var out = new ArrayList<Reaction>();
        for (int i = 0; i < rows.size(); i++) {
            Reaction read = rows.get(i) instanceof Map<?, ?> row ? reaction(row, i + 1, human, zone) : null;
            if (read == null) notes.add(new Note("warn.reaction", i + 1));
            else out.add(read);
        }
        return List.copyOf(out);
    }

    private static Reaction reaction(Map<?, ?> row, int number, boolean human, ZoneId zone) {
        // YAML reads a bare "on" key as true.
        Object on = row.containsKey("on") ? row.get("on") : row.get(Boolean.TRUE);
        for (Object key : row.keySet())
            if (!Boolean.TRUE.equals(key) && !REACTION_FIELDS.contains(String.valueOf(key))) return null;
        String play = row.get("play") == null ? "" : String.valueOf(row.get("play"));
        // Only a player model can move its arms.
        if (!(on instanceof String event && (event.matches("near|click|idle|success|refused") || event.matches(EVENT)))) return null;
        // Any role can walk; only a player model can move its arms.
        if (!play.isEmpty() && !play.equals("spin") && (!human || !Animations.has(play))) return null;
        String sound = row.get("sound") == null ? "" : String.valueOf(row.get("sound"));
        if (!sound.isEmpty() && !sound.matches("[a-z0-9_.]{1,64}")) return null;
        Object wait = row.get("cooldown") == null ? 0 : row.get("cooldown");
        if (!(wait instanceof Integer cooldown) || cooldown < 0) return null;
        Object odds = row.get("chance") == null ? 100 : row.get("chance");
        if (!(odds instanceof Integer chance) || chance < 1 || chance > 100) return null;
        if (row.get("when") instanceof Map<?, ?> rule && !rule.keySet().stream().allMatch(key -> Schedule.FIELDS.contains(String.valueOf(key)))) return null;
        try {
            List<String> say = lines(row.get("say"), "say");
            if (play.isEmpty() && sound.isEmpty() && say.isEmpty()) return null;
            // Idle has nobody to talk to, and must pause.
            if ("idle".equals(on) && (play.isEmpty() || !sound.isEmpty() || !say.isEmpty() || cooldown < 5)) return null;
            var require = new ArrayList<Require>();
            if (row.get("require") != null) {
                if (!(row.get("require") instanceof List<?> conditions)) return null;
                for (Object condition : conditions) {
                    // A limit this version cannot read must not silently not count.
                    if (!(condition instanceof Map<?, ?> one) || !(one.get("id") instanceof String id) || !id.matches(CALL_ID)
                            || !one.keySet().stream().allMatch(key -> Set.of("id", "args").contains(String.valueOf(key)))) return null;
                    require.add(new Require(id, args(one.get("args"), "reactions")));
                }
            }
            String permission = row.get("permission") == null ? "" : String.valueOf(row.get("permission"));
            return new Reaction(event, play, sound, say, cooldown, chance, Schedule.parse(row.get("when"), zone), List.copyOf(require), permission, number);
        } catch (IllegalArgumentException wrong) {
            return null;
        }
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

    /** A button without a face, with an action. */
    private static Button click(Object value, String name, ZoneId zone) {
        if (!(value instanceof Map<?, ?> row)) throw new Note.Refused("err.pack.button", "click", "-");
        for (String shown : List.of("label", "icon", "text", "buttons"))
            if (row.containsKey(shown)) throw new Note.Refused("err.pack.button", "click", shown);
        var whole = new LinkedHashMap<Object, Object>(row);
        whole.put("label", name);
        return button(whole, "click", MAX_DEPTH, zone);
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
        } else if (!action.isEmpty() && !action.matches(NpcPack.CALL_ID)) throw new Note.Refused("err.pack.button", at, "action");
        var require = new ArrayList<Require>();
        if (row.get("require") != null) {
            if (!(row.get("require") instanceof List<?> conditions)) throw new Note.Refused("err.pack.button", at, "require");
            for (Object condition : conditions) {
                if (!(condition instanceof Map<?, ?> one) || !(one.get("id") instanceof String id) || !id.matches(NpcPack.CALL_ID))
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
                replies(row.get("reply"), at), string(row, "permission", at), when, hidden);
    }

    /** A text or a list is what the role says when it worked; a mapping has lines for each result. */
    private static Map<String, List<String>> replies(Object value, String at) {
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> codes)) return Map.of("done", lines(value, at + " reply"));
        var out = new LinkedHashMap<String, List<String>>();
        codes.forEach((code, said) -> {
            if (!String.valueOf(code).matches("[a-z][a-z0-9-]{0,31}")) throw new Note.Refused("err.pack.button", at, "reply." + code);
            out.put(String.valueOf(code), lines(said, at + " reply." + code));
        });
        return Collections.unmodifiableMap(out);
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
