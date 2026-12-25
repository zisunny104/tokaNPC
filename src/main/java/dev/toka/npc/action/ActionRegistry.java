package dev.toka.npc.action;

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
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

/** What other plugins offer: actions a button can run and conditions it can require. Their failures end here. */
public final class ActionRegistry {
    /** The key under which an action hands back its code. */
    private static final String RESULT = "result";

    /**
     * How an action ended.
     *
     * @param code such as done or used: which of the lines the role says
     * @param data the values for the placeholders of that line
     */
    public record Result(String code, Map<String, String> data) {
        /** The pack does not let the player do it now, or the action broke or is missing. */
        public static final Result CLOSED = new Result("closed", Map.of()), FAILED = new Result("failed", Map.of());
    }

    public record Action(Plugin owner, String id, String name, String description, List<String> required, List<String> optional,
                         BiPredicate<Player, Map<String, String>> available, BiFunction<Player, Map<String, String>, CompletionStage<Map<String, String>>> run) {}

    public record Condition(Plugin owner, String id, String description, List<String> required, List<String> optional,
                            BiPredicate<Player, Map<String, String>> test) {}

    private final Map<String, Action> actions = new TreeMap<>();
    private final Map<String, Condition> conditions = new TreeMap<>();
    private final Map<String, Function<Map<String, String>, String>> checks = new HashMap<>();
    private final WarnOnce warned = new WarnOnce();
    private final Consumer<Note> warn;
    private final Executor serverThread;

    /**
     * @param warn         receives each cause of a failing callback once
     * @param serverThread runs a task on the server thread, at once when already there
     */
    public ActionRegistry(Consumer<Note> warn, Executor serverThread) {
        this.warn = warn;
        this.serverThread = serverThread;
    }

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
    public boolean usable(NpcPack.Button button, Player player, Map<String, String> about, Instant now) {
        if (!allowed(button, player, about, now)) return false;
        if (!button.buttons().isEmpty()) return button.buttons().stream().anyMatch(child -> usable(child, player, about, now));
        if (button.action().isEmpty()) return true;
        Action action = actions.get(button.action());
        return action != null && button.args().keySet().containsAll(action.required())
                && (action.available() == null || test(action.id(), action.available(), player, merged(button.args(), about)));
    }

    /** Whether the pack lets this player do it now: its when, permission and require. Says nothing about the action itself. */
    public boolean allowed(NpcPack.Button button, Player player, Map<String, String> about, Instant now) {
        if (button.hidden() != null || !button.when().matches(now)) return false;
        return meets(button.permission(), button.require(), player, about);
    }

    /** Whether the player has the permission, if one is named, and every condition holds. */
    public boolean meets(String permission, List<NpcPack.Require> required, Player player, Map<String, String> about) {
        if (!permission.isEmpty() && !player.hasPermission(permission)) return false;
        for (var require : required) {
            Condition condition = conditions.get(require.id());
            // An argument the condition does not know may be a limit that would silently not count.
            if (condition == null || !require.args().keySet().containsAll(condition.required())
                    || require.args().keySet().stream().anyMatch(name -> !knows(condition.required(), condition.optional(), name))
                    || !test(condition.id(), condition.test(), player, merged(require.args(), about))) return false;
        }
        return true;
    }

    private boolean test(String id, BiPredicate<Player, Map<String, String>> test, Player player, Map<String, String> args) {
        try {
            return test.test(player, args);
        } catch (Exception | LinkageError failure) {
            failed(id, failure);
            return false;
        }
    }

    /**
     * Runs the action of a button.
     *
     * @param done gets the result on the server thread, now or much later; null when there is nothing to say; never, when the
     *             action does not end
     */
    public void run(NpcPack.Button button, Player player, Map<String, String> about, Consumer<Result> done) {
        Action action = actions.get(button.action());
        if (action == null || !button.args().keySet().containsAll(action.required())) {
            done.accept(Result.FAILED);
            return;
        }
        CompletionStage<?> ending;
        try {
            ending = Objects.requireNonNull(action.run().apply(player, merged(button.args(), about)), "result");
        } catch (Exception | LinkageError failure) {
            failed(action.id(), failure);
            done.accept(Result.FAILED);
            return;
        }
        ending.whenComplete((value, failure) -> serverThread.execute(() -> done.accept(result(action.id(), value, failure))));
    }

    private Result result(String id, Object value, Throwable failure) {
        if (failure == null && value == null) return null;
        if (failure == null && value instanceof Map<?, ?> map && map.get(RESULT) instanceof String code) {
            var data = new LinkedHashMap<String, String>();
            map.forEach((key, one) -> { if (one != null && !RESULT.equals(key)) data.put(String.valueOf(key), String.valueOf(one)); });
            return new Result(code, Collections.unmodifiableMap(data));
        }
        if (failure == null) failed(id, new IllegalArgumentException("no " + RESULT + ": " + value));
        else failed(id, failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure);
        return Result.FAILED;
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

    /** The same for one button, such as the click of a pack. */
    public List<Note> problems(NpcPack.Button button) { return problems(List.of(button)).getOrDefault("1", List.of()); }

    /** What keeps a reaction from ever happening. */
    public List<Note> problems(NpcPack.Reaction reaction) {
        var notes = new ArrayList<Note>();
        conditions(reaction.require(), notes);
        return notes;
    }

    private void conditions(List<NpcPack.Require> required, List<Note> notes) {
        for (var require : required) {
            Condition condition = conditions.get(require.id());
            if (condition == null) notes.add(new Note("check.condition", require.id()));
            else arguments(condition.required(), condition.optional(), require.args(), require.id(), notes);
        }
    }

    private void problems(List<NpcPack.Button> buttons, String path, Map<String, List<Note>> out) {
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            var notes = new ArrayList<Note>();
            if (button.hidden() != null) notes.add(button.hidden());
            conditions(button.require(), notes);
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
        arguments(action.required(), action.optional(), button.args(), action.id(), notes);
        var check = checks.get(action.id());
        if (check == null || notes.size() > before) return;
        try {
            String reason = check.apply(button.args());
            if (reason != null) notes.add(new Note("check.refused", action.id(), reason));
        } catch (Exception | LinkageError failure) {
            notes.add(new Note("check.refused", action.id(), failure));
        }
    }

    private static void arguments(List<String> required, List<String> optional, Map<String, String> args, String id, List<Note> notes) {
        for (String name : required) if (!args.containsKey(name)) notes.add(new Note("check.missing", id, name));
        for (String name : args.keySet()) if (!knows(required, optional, name)) notes.add(new Note("check.unknown", id, name));
    }

    private static boolean knows(List<String> required, List<String> optional, String name) { return required.contains(name) || optional.contains(name); }
}
