package dev.toka.npc.menu;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.action.ActionRegistry.Result;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** Runs the actions of a role for a player and lets the role say what came of it, in the chat of that player only. */
public final class ActionRunner {
    /** After this long the player may start something again although the last action has no result yet. */
    static final long PATIENCE = 10_000;
    private final ActionRegistry actions;
    private final Texts texts;
    private final Replies replies;
    private final Clock clock;
    /** The players whose last action has not ended, and since when. */
    private final Map<UUID, Long> busy = new HashMap<>();

    public ActionRunner(ActionRegistry actions, Supplier<Settings> settings, Texts texts, Clock clock) {
        this.actions = actions;
        this.texts = texts;
        this.clock = clock;
        this.replies = new Replies(texts, () -> settings.get().zone(), clock);
    }

    /** Runs the action of a button or click. Until its result is there, another one of the same player is ignored. */
    void run(Player player, NpcEntity npc, NpcPack.Button button) {
        UUID id = player.getUniqueId();
        Long now = clock.millis(), since = busy.get(id);
        if (since != null && now - since < PATIENCE) return;
        String name = npc.role().name();
        if (!actions.allowed(button, player, about(npc), clock.instant())) {
            answer(player, name, button.reply(), Result.CLOSED);
            return;
        }
        busy.put(id, now);
        actions.run(button, player, about(npc), result -> {
            busy.remove(id, now);
            // May come long after the click: the player can be gone, and so can the role.
            if (result != null && player.isOnline()) answer(player, name, button.reply(), result);
        });
    }

    void answer(Player player, String name, Map<String, List<String>> written, Result result) {
        say(player, name, replies.line(written, result, player.getName()));
    }

    void say(Player player, String name, String line) {
        if (!line.isEmpty()) player.sendMessage(texts.text("menu.say", name, line));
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

    void forget(UUID player) { busy.remove(player); }
}
