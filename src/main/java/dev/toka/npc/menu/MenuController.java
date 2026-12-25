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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The windows of the roles. Everything is checked again when the player answers, because the world went on meanwhile. */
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
    private final Spawner spawner;
    private final Supplier<Settings> settings;
    private final Texts texts;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public MenuController(ActionRegistry actions, Spawner spawner, Supplier<Settings> settings, Texts texts) {
        this.actions = actions;
        this.spawner = spawner;
        this.settings = settings;
        this.texts = texts;
    }

    void open(Player player, NpcEntity npc) {
        var role = npc.role();
        if (usable(player, npc, role.pack().buttons()).isEmpty()) say(player, role.name(), role.pack().greeting());
        else show(player, npc, List.of());
    }

    private List<NpcPack.Button> usable(Player player, NpcEntity npc, List<NpcPack.Button> buttons) {
        var about = about(npc);
        Instant now = Instant.now();
        return buttons.stream().filter(button -> actions.usable(button, player, about, now)).toList();
    }

    /** The values every callback gets about the role. */
    static Map<String, String> about(NpcEntity npc) {
        Entity entity = npc.entity();
        var out = new LinkedHashMap<String, String>();
        out.put("npc.id", npc.role().id());
        out.put("npc.pack", npc.role().pack().id());
        out.put("npc.world", entity.getLevel().getFolderName());
        out.put("npc.x", String.valueOf(entity.x));
        out.put("npc.y", String.valueOf(entity.y));
        out.put("npc.z", String.valueOf(entity.z));
        return out;
    }

    /** The buttons below a path; an empty path is the first window. */
    private void show(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        var role = npc.role();
        var choices = new ArrayList<Choice>();
        for (var button : usable(player, npc, path.isEmpty() ? role.pack().buttons() : path.getLast().buttons())) {
            var next = new ArrayList<>(path);
            next.add(button);
            choices.add(new Choice(button.label(), button.icon(), next, now -> press(player, now, next)));
        }
        if (!path.isEmpty()) choices.add(back(player, npc, path));
        send(player, npc, path.isEmpty() ? any(role.pack().greeting()) : "", choices);
    }

    private Choice back(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        var parent = path.subList(0, path.size() - 1);
        return new Choice(texts.text("menu.back"), "textures/ui/arrow_left", parent, now -> show(player, now, parent));
    }

    private void press(Player player, NpcEntity npc, List<NpcPack.Button> path) {
        var button = path.getLast();
        if (!button.buttons().isEmpty()) show(player, npc, path);
        else if (!button.text().isEmpty()) read(player, npc, path, 0);
        else {
            String name = npc.role().name();
            actions.run(button, player, about(npc), outcome -> ended(player, name, button, outcome));
        }
    }

    /** May come long after the press: the player can be gone, and so can the role. */
    private void ended(Player player, String name, NpcPack.Button button, ActionRegistry.Outcome outcome) {
        if (!player.isOnline()) return;
        switch (outcome) {
            case DONE -> say(player, name, button.reply());
            case FAILED -> player.sendMessage(texts.text("menu.unavailable"));
            case REFUSED, DROPPED -> { } // the player knows why
        }
    }

    /** One page of a guide text. */
    private void read(Player player, NpcEntity npc, List<NpcPack.Button> path, int page) {
        var pages = path.getLast().text();
        var choices = new ArrayList<Choice>();
        if (page + 1 < pages.size())
            choices.add(new Choice(texts.text("menu.next", page + 2, pages.size()), "textures/ui/arrow_right", path, now -> read(player, now, path, page + 1)));
        if (page > 0)
            choices.add(new Choice(texts.text("menu.previous", page, pages.size()), "textures/ui/arrow_left", path, now -> read(player, now, path, page - 1)));
        choices.add(back(player, npc, path));
        send(player, npc, pages.get(page), choices);
    }

    private void send(Player player, NpcEntity npc, String content, List<Choice> choices) {
        var window = new FormWindowSimple(npc.role().name(), content);
        for (Choice choice : choices)
            window.addButton(choice.icon().isEmpty() ? new ElementButton(choice.label())
                    : new ElementButton(choice.label(), new ElementButtonImageData("path", choice.icon())));
        int form = player.showFormWindow(window);
        if (form >= 0) sessions.put(player.getUniqueId(), new Session(form, npc.role().id(), System.currentTimeMillis() + LIFETIME, List.copyOf(choices)));
    }

    private void say(Player player, String name, List<String> lines) {
        String line = any(lines);
        if (!line.isEmpty()) player.sendMessage(texts.text("menu.say", name, line));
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

    void forget(UUID player) { sessions.remove(player); }

    public void purge() {
        long now = System.currentTimeMillis();
        sessions.values().removeIf(session -> session.expired(now));
    }

    public void clear() { sessions.clear(); }
}
