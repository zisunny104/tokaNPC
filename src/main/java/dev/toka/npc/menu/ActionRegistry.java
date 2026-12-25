package dev.toka.npc.menu;

import cn.nukkit.Player;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.WarnOnce;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

/** What other plugins offer: actions a button can run and conditions it can require. Their failures end here. */
public final class ActionRegistry {
    enum Outcome { DONE, REFUSED, FAILED }

    public record Action(Plugin owner, String id, String name, String description, List<String> required, List<String> optional,
                         BiPredicate<Player, Map<String, String>> available, BiPredicate<Player, Map<String, String>> run) {}

    public record Condition(Plugin owner, String id, String description, List<String> required, BiPredicate<Player, Map<String, String>> test) {}

    private final Map<String, Action> actions = new TreeMap<>();
    private final Map<String, Condition> conditions = new TreeMap<>();
    private final Map<String, Function<Map<String, String>, String>> checks = new HashMap<>();
    private final WarnOnce warned = new WarnOnce();
    private final Consumer<Note> warn;

    /** @param warn receives each cause of a failing callback once */
    public ActionRegistry(Consumer<Note> warn) { this.warn = warn; }

    public void register(Action action) {
        claim(action.owner(), action.id(), actions.containsKey(action.id()) ? actions.get(action.id()).owner() : null);
        Objects.requireNonNull(action.run(), "run");
        actions.put(action.id(), action);
    }

    public void register(Condition condition) {
        claim(condition.owner(), condition.id(), conditions.containsKey(condition.id()) ? conditions.get(condition.id()).owner() : null);
        Objects.requireNonNull(condition.test(), "test");
        conditions.put(condition.id(), condition);
    }

    public void check(Plugin owner, String id, Function<Map<String, String>, String> check) {
        Action action = actions.get(id);
        if (action == null || !same(action.owner(), owner)) throw new IllegalStateException("Not an action of this plugin: " + id);
        checks.put(id, Objects.requireNonNull(check, "check"));
    }

    private static void claim(Plugin owner, String id, Plugin holder) {
        Objects.requireNonNull(owner, "owner");
        if (id == null || !id.matches(NpcPack.CALL_ID)) throw new IllegalArgumentException("Invalid ID: " + id);
        if (holder != null && !same(holder, owner)) throw new IllegalStateException(id + " belongs to " + holder.getName());
    }

    /** By name: a reloaded plugin is another object. */
    private static boolean same(Plugin one, Plugin other) { return one.getName().equals(other.getName()); }

    public void unregister(Plugin owner, String id) {
        Action action = actions.get(id);
        if (action == null || !same(action.owner(), owner)) return;
        actions.remove(id);
        checks.remove(id);
    }

    /** Removes everything a plugin offers, when it is disabled. */
    public void drop(Plugin owner) {
        for (Action action : List.copyOf(actions.values())) if (same(action.owner(), owner)) unregister(owner, action.id());
        conditions.values().removeIf(condition -> same(condition.owner(), owner));
    }

    public List<Action> actions() { return List.copyOf(actions.values()); }

    public List<Condition> conditions() { return List.copyOf(conditions.values()); }

    /**
     * Whether a button is shown and may be pressed by this player now.
     *
     * @param about the npc.* values handed to the callbacks
     */
    boolean usable(NpcPack.Button button, Player player, Map<String, String> about, Instant now) {
        if (button.hidden() != null || !button.when().matches(now)) return false;
        if (!button.permission().isEmpty() && !player.hasPermission(button.permission())) return false;
        for (var require : button.require()) {
            Condition condition = conditions.get(require.id());
            if (condition == null || !require.args().keySet().containsAll(condition.required())
                    || !test(condition.id(), condition.test(), player, merged(require.args(), about))) return false;
        }
        if (!button.buttons().isEmpty()) return button.buttons().stream().anyMatch(child -> usable(child, player, about, now));
        if (button.action().isEmpty()) return true;
        Action action = actions.get(button.action());
        return action != null && button.args().keySet().containsAll(action.required())
                && (action.available() == null || test(action.id(), action.available(), player, merged(button.args(), about)));
    }

    private boolean test(String id, BiPredicate<Player, Map<String, String>> test, Player player, Map<String, String> args) {
        try {
            return test.test(player, args);
        } catch (Exception | LinkageError failure) {
            failed(id, failure);
            return false;
        }
    }

    Outcome run(NpcPack.Button button, Player player, Map<String, String> about) {
        Action action = actions.get(button.action());
        if (action == null) return Outcome.FAILED;
        try {
            return action.run().test(player, merged(button.args(), about)) ? Outcome.DONE : Outcome.REFUSED;
        } catch (Exception | LinkageError failure) {
            failed(action.id(), failure);
            return Outcome.FAILED;
        }
    }

    private void failed(String id, Throwable failure) {
        if (warned.first(id + failure)) warn.accept(new Note("log.actionFailed", id, failure));
    }

    public void clearWarnings() { warned.clear(); }

    private static Map<String, String> merged(Map<String, String> args, Map<String, String> about) {
        var out = new LinkedHashMap<>(args);
        out.putAll(about);
        return Collections.unmodifiableMap(out);
    }

    /** What keeps the buttons of a pack from working, for the administrator; the key is the path of the button, such as 2.1. */
    public Map<String, List<Note>> problems(List<NpcPack.Button> buttons) {
        var out = new LinkedHashMap<String, List<Note>>();
        problems(buttons, "", out);
        return out;
    }

    private void problems(List<NpcPack.Button> buttons, String path, Map<String, List<Note>> out) {
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            var notes = new ArrayList<Note>();
            if (button.hidden() != null) notes.add(button.hidden());
            for (var require : button.require()) {
                Condition condition = conditions.get(require.id());
                if (condition == null) notes.add(new Note("check.condition", require.id()));
                else missing(condition.required(), require.args(), require.id(), notes);
            }
            if (!button.action().isEmpty()) action(button, notes);
            if (!notes.isEmpty()) out.put(path + (i + 1), notes);
            problems(button.buttons(), path + (i + 1) + ".", out);
        }
    }

    private void action(NpcPack.Button button, List<Note> notes) {
        Action action = actions.get(button.action());
        if (action == null) {
            notes.add(new Note("check.action", button.action()));
            return;
        }
        int before = notes.size();
        missing(action.required(), button.args(), action.id(), notes);
        for (String name : button.args().keySet())
            if (!action.required().contains(name) && !action.optional().contains(name)) notes.add(new Note("check.unknown", action.id(), name));
        var check = checks.get(action.id());
        if (check == null || notes.size() > before) return;
        try {
            String reason = check.apply(button.args());
            if (reason != null) notes.add(new Note("check.refused", action.id(), reason));
        } catch (Exception | LinkageError failure) {
            notes.add(new Note("check.refused", action.id(), failure));
        }
    }

    private static void missing(List<String> required, Map<String, String> args, String id, List<Note> notes) {
        for (String name : required) if (!args.containsKey(name)) notes.add(new Note("check.missing", id, name));
    }
}
