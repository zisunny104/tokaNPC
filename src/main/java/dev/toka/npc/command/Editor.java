package dev.toka.npc.command;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementDropdown;
import cn.nukkit.form.element.ElementInput;
import cn.nukkit.form.response.FormResponseCustom;
import cn.nukkit.form.response.FormResponseModal;
import cn.nukkit.form.response.FormResponseSimple;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowCustom;
import cn.nukkit.form.window.FormWindowModal;
import cn.nukkit.form.window.FormWindowSimple;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.place.Gaze;
import dev.toka.npc.place.Placement;
import dev.toka.npc.place.PlacementStore;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Texts;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The windows of administrators. They only collect what a command needs and then run that command, so checks, messages and
 * permissions are the same either way; the permission is checked again for every answer.
 */
public final class Editor implements Listener {
    private record Open(int form, Consumer<FormWindow> answer) {}

    private final NpcCommand command;
    private final Texts texts;
    private final PackRegistry packs;
    private final PlacementStore placements;
    private final Map<UUID, Open> open = new HashMap<>();

    Editor(NpcCommand command, Texts texts, PackRegistry packs, PlacementStore placements) {
        this.command = command;
        this.texts = texts;
        this.packs = packs;
        this.placements = placements;
    }

    /** All placements, with a way to add one. */
    public void list(Player player) {
        var rows = List.copyOf(placements.all());
        var window = new FormWindowSimple(texts.text("edit.title"), texts.text("edit.hint"));
        window.addButton(new ElementButton(texts.text("edit.add")));
        for (Placement one : rows) window.addButton(new ElementButton(texts.text("edit.row", one.id(), one.pack())));
        show(player, window, answered -> {
            int clicked = ((FormResponseSimple) answered.getResponse()).getClickedButtonId();
            if (clicked == 0) add(player);
            else if (clicked <= rows.size()) edit(player, rows.get(clicked - 1).id());
        });
    }

    /** One placement. */
    public void edit(Player player, String id) {
        Placement one = placements.get(id);
        if (one == null) {
            run(player, "info", id); // says that there is none, or which plugin it belongs to
            return;
        }
        var window = new FormWindowSimple(texts.text("edit.row", one.id(), one.pack()), texts.text("edit.where", one.world(),
                Math.floor(one.x()), Math.floor(one.y()), Math.floor(one.z())));
        var steps = new ArrayList<Runnable>();
        button(window, steps, "edit.move", () -> move(player, id));
        button(window, steps, "edit.face", () -> face(player, id));
        button(window, steps, one.hidden() ? "edit.show" : "edit.hide", () -> again(player, id, one.hidden() ? "show" : "hide", id));
        button(window, steps, "edit.name", () -> name(player, id));
        button(window, steps, "edit.time", () -> time(player, id));
        button(window, steps, "edit.pack", () -> pack(player, id));
        button(window, steps, "edit.check", () -> run(player, "info", id));
        button(window, steps, "edit.tp", () -> run(player, "tp", id));
        button(window, steps, "edit.remove", () -> remove(player, id));
        button(window, steps, "edit.back", () -> list(player));
        show(player, window, answered -> {
            int clicked = ((FormResponseSimple) answered.getResponse()).getClickedButtonId();
            if (clicked >= 0 && clicked < steps.size()) steps.get(clicked).run();
        });
    }

    private void button(FormWindowSimple window, List<Runnable> steps, String key, Runnable step) {
        window.addButton(new ElementButton(texts.text(key)));
        steps.add(step);
    }

    private void add(Player player) {
        var ids = packs.ids();
        if (ids.isEmpty()) {
            player.sendMessage(texts.text("edit.noPacks"));
            return;
        }
        var window = new FormWindowCustom(texts.text("edit.add"));
        window.addElement(new ElementDropdown(texts.text("edit.packLabel"), ids));
        window.addElement(new ElementInput(texts.text("edit.idLabel")));
        show(player, window, answered -> {
            var response = (FormResponseCustom) answered.getResponse();
            String pack = response.getDropdownResponse(0).getElementContent();
            String id = response.getInputResponse(1).strip();
            if (id.isEmpty()) run(player, "place", pack);
            else run(player, "place", pack, id);
        });
    }

    /** Says so when the placement was removed while the window was open. */
    private Placement present(Player player, String id) {
        Placement one = placements.get(id);
        if (one == null) run(player, "info", id);
        return one;
    }

    private void name(Player player, String id) {
        Placement one = present(player, id);
        if (one == null) return;
        var window = new FormWindowCustom(texts.text("edit.name"));
        window.addElement(new ElementInput(texts.text("edit.nameLabel"), "", one.name()));
        show(player, window, answered -> {
            String name = ((FormResponseCustom) answered.getResponse()).getInputResponse(0).strip();
            var words = new ArrayList<>(List.of("name", id));
            words.addAll(List.of((name.isEmpty() ? "-" : name).split(" ")));
            again(player, id, words.toArray(String[]::new));
        });
    }

    private void time(Player player, String id) {
        Placement one = present(player, id);
        if (one == null) return;
        var rule = one.whenText();
        var window = new FormWindowCustom(texts.text("edit.time"));
        window.addElement(new ElementInput(texts.text("edit.fromLabel"), "2027-01-01", String.valueOf(rule.getOrDefault("from", ""))));
        window.addElement(new ElementInput(texts.text("edit.untilLabel"), "2027-01-08", String.valueOf(rule.getOrDefault("until", ""))));
        show(player, window, answered -> {
            var response = (FormResponseCustom) answered.getResponse();
            String from = response.getInputResponse(0).strip(), until = response.getInputResponse(1).strip();
            again(player, id, "time", id, from.isEmpty() ? "-" : from, until.isEmpty() ? "-" : until);
        });
    }

    private void pack(Player player, String id) {
        Placement one = present(player, id);
        if (one == null) return;
        var ids = packs.ids();
        if (ids.isEmpty()) {
            player.sendMessage(texts.text("edit.noPacks"));
            return;
        }
        var window = new FormWindowCustom(texts.text("edit.pack"));
        window.addElement(new ElementDropdown(texts.text("edit.packLabel"), ids, Math.max(0, ids.indexOf(one.pack()))));
        show(player, window, answered -> again(player, id, "pack-set", id,
                ((FormResponseCustom) answered.getResponse()).getDropdownResponse(0).getElementContent()));
    }

    private void remove(Player player, String id) {
        ask(player, id, texts.text("edit.remove"), texts.text("edit.removeAsk", id), () -> run(player, "remove", id, "confirm"));
    }

    private void move(Player player, String id) {
        Placement one = present(player, id);
        if (one == null) return;
        String where = one.world() + " " + (int) Math.floor(one.x()) + " " + (int) Math.floor(one.y()) + " " + (int) Math.floor(one.z());
        ask(player, id, texts.text("edit.move"), texts.text("edit.moveAsk", id, where), () -> again(player, id, "move", id));
    }

    /** Towards the feet of the player, wherever the player looks; the command without an angle takes the direction of the player instead. */
    private void face(Player player, String id) {
        Placement one = present(player, id);
        if (one == null) return;
        if (!player.getLevel().getFolderName().equalsIgnoreCase(one.world())) {
            player.sendMessage(texts.text("err.otherWorld", one.world()));
            return;
        }
        double yaw = Gaze.facing(player.x - one.x(), 0, player.z - one.z())[0];
        again(player, id, "turn", id, String.valueOf(Math.round(yaw) % 360));
    }

    /** Asks before something that cannot be undone; anything but yes leads back to the placement. */
    private void ask(Player player, String id, String title, String question, Runnable yes) {
        var window = new FormWindowModal(title, question, title, texts.text("edit.back"));
        show(player, window, answered -> {
            if (((FormResponseModal) answered.getResponse()).getClickedButtonId() == 0) yes.run();
            else edit(player, id);
        });
    }

    private void run(Player player, String... words) { command.execute(player, "npc", words); }

    /** Runs a command and shows the placement again, with what it is now. */
    private void again(Player player, String id, String... words) {
        run(player, words);
        if (placements.get(id) != null) edit(player, id);
    }

    private void show(Player player, FormWindow window, Consumer<FormWindow> answer) {
        if (!player.hasPermission(Permissions.ADMIN)) {
            player.sendMessage(texts.text("err.permission"));
            return;
        }
        int form = player.showFormWindow(window);
        if (form >= 0) open.put(player.getUniqueId(), new Open(form, answer));
    }

    @EventHandler public void onForm(PlayerFormRespondedEvent event) {
        Player player = event.getPlayer();
        Open waiting = open.get(player.getUniqueId());
        if (waiting == null || waiting.form() != event.getFormID()) return;
        open.remove(player.getUniqueId());
        if (event.wasClosed() || event.getResponse() == null) return;
        if (!player.hasPermission(Permissions.ADMIN)) player.sendMessage(texts.text("err.permission"));
        else waiting.answer().accept(event.getWindow());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { open.remove(event.getPlayer().getUniqueId()); }
}
