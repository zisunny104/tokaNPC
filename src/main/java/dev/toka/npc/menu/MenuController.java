package dev.toka.npc.menu;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementButtonImageData;
import cn.nukkit.form.response.FormResponseSimple;
import cn.nukkit.form.window.FormWindowSimple;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.place.Spawner;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Decides what a click on a role does, and runs its windows. Everything is checked again when the player answers, because the world went on meanwhile. */
public final class MenuController {
    static final long LIFETIME = 5 * 60_000L;

    /**
     * @param path the button this choice comes from with its parents, empty for a plain way back
     * @param run  gets the entity of the moment: the role may have been built again since the window opened
     */
    record Choice(String label, String icon, List<NpcPack.Button> path, Consumer<NpcEntity> run) {}

    /**
     * One open window of a player.
     *
     * @param npc the ID of the role
     */
    record Session(int form, String npc, long expires, List<Choice> choices) {
        /** @return the choice, or null when the answer is not for this window or not one of its buttons */
        Choice answer(int form, int button) {
            return form == this.form && button >= 0 && button < choices.size() ? choices.get(button) : null;
        }

        boolean expired(long now) { return now >= expires; }
    }

    private final ActionRegistry actions;
    private final ActionRunner runner;
    private final Spawner spawner;
    private final Supplier<Settings> settings;
    private final Texts texts;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public MenuController(ActionRegistry actions, ActionRunner runner, Spawner spawner, Supplier<Settings> settings, Texts texts) {
        this.actions = actions;
        this.runner = runner;
        this.spawner = spawner;
        this.settings = settings;
        this.texts = texts;
    }

    /**
     * What a click on a role does. A window opens only when there is something to choose: one action or a single usable button
     * runs at once, and a role with neither says its greeting.
     *
     * @param greeted whether the role has said something to this click already, which then stands for the greeting
     */
    void click(Player player, NpcEntity npc, boolean greeted) {
        var pack = npc.role().pack();
        if (pack.click() != null) runner.run(player, npc, pack.click());
        else choose(player, npc, List.of(), greeted);
    }

    /** The buttons below a path; an empty path is the first level. */
    private void choose(Player player, NpcEntity npc, List<NpcPack.Button> path) { choose(player, npc, path, false); }

    private void choose(Player player, NpcEntity npc, List<NpcPack.Button> path, boolean greeted) {
        var role = npc.role();
        var buttons = level(player, npc, path);
        if (buttons.size() > 1) show(player, npc, path, buttons);
        else if (buttons.size() == 1) press(player, npc, below(path, buttons.getFirst()));
        else if (!role.pack().greeting().isEmpty()) {
            if (!greeted) runner.say(player, role.name(), any(role.pack().greeting()));
        }
        else if (!role.pack().buttons().isEmpty()) runner.answer(player, role.name(), Map.of(), ActionRegistry.Result.CLOSED);
    }

    private List<NpcPack.Button> level(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        return usable(player, npc, path.isEmpty() ? npc.role().pack().buttons() : path.getLast().buttons());
    }

    private static List<NpcPack.Button> below(List<NpcPack.Button> path, NpcPack.Button button) {
        var next = new ArrayList<>(path);
        next.add(button);
        return next;
    }

    private List<NpcPack.Button> usable(Player player, NpcEntity npc, List<NpcPack.Button> buttons) {
        var about = npc.about();
        Instant now = Instant.now();
        return buttons.stream().filter(button -> actions.usable(button, player, about, now)).toList();
    }

    private void show(Player player, NpcEntity npc, List<NpcPack.Button> path, List<NpcPack.Button> buttons) {
        var choices = new ArrayList<Choice>();
        for (var button : buttons) {
            var next = below(path, button);
            choices.add(new Choice(button.label(), button.icon(), next, now -> press(player, now, next)));
        }
        // Without another choice above, the way back would only lead here again.
        var parent = path.isEmpty() ? path : path.subList(0, path.size() - 1);
        if (!path.isEmpty() && level(player, npc, parent).size() > 1)
            choices.add(new Choice(texts.text("menu.back"), "textures/ui/arrow_left", parent, now -> choose(player, now, parent)));
        send(player, npc, path.isEmpty() ? any(npc.role().pack().greeting()) : "", choices);
    }

    private void press(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        var button = path.getLast();
        if (!button.buttons().isEmpty()) choose(player, npc, path);
        else if (button.text().isEmpty()) runner.run(player, npc, button);
        else for (String line : button.text()) runner.say(player, npc.role().name(), line);
    }

    private void send(Player player, NpcEntity npc, String content, List<Choice> choices) {
        var window = new FormWindowSimple(npc.role().name(), content);
        for (Choice choice : choices)
            window.addButton(choice.icon().isEmpty() ? new ElementButton(choice.label())
                    : new ElementButton(choice.label(), new ElementButtonImageData("path", choice.icon())));
        int form = player.showFormWindow(window);
        if (form >= 0) sessions.put(player.getUniqueId(), new Session(form, npc.role().id(), System.currentTimeMillis() + LIFETIME, List.copyOf(choices)));
    }

    private static String any(List<String> lines) {
        return lines.isEmpty() ? "" : lines.get(ThreadLocalRandom.current().nextInt(lines.size()));
    }

    void handle(PlayerFormRespondedEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.form() != event.getFormID()) return;
        sessions.remove(player.getUniqueId());
        if (event.wasClosed() || !(event.getResponse() instanceof FormResponseSimple response)) return;
        Choice choice = session.answer(event.getFormID(), response.getClickedButtonId());
        if (choice == null) return;
        NpcEntity npc = spawner.live(session.npc());
        if (session.expired(System.currentTimeMillis()) || npc == null) player.sendMessage(texts.text("menu.expired"));
        else if (!near(player, npc.entity(), settings.get().menuDistance())) player.sendMessage(texts.text("menu.far"));
        else if (!allowed(player, npc, choice.path())) player.sendMessage(texts.text("menu.unavailable"));
        else choice.run().accept(npc);
    }

    static boolean near(Player player, Entity entity, double distance) {
        return player.isOnline() && player.isAlive() && player.getLevel() == entity.getLevel() && player.distanceSquared(entity) <= distance * distance;
    }

    /** The whole path must still be usable, and still be part of the pack: the role may have been built again since. */
    private boolean allowed(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        var level = npc.role().pack().buttons();
        for (var button : path) {
            if (!level.contains(button) || usable(player, npc, List.of(button)).isEmpty()) return false;
            level = button.buttons();
        }
        return player.hasPermission(Permissions.USE);
    }

    void forget(UUID player) {
        sessions.remove(player);
        runner.forget(player);
    }

    public void purge() {
        long now = System.currentTimeMillis();
        sessions.values().removeIf(session -> session.expired(now));
    }

    public void clear() { sessions.clear(); }
}
