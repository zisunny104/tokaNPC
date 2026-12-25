package dev.toka.npc.place;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.network.protocol.PlaySoundPacket;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.look.Animations;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;

import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/** Plays the reactions of the roles: when a player walks up, and on a click. */
public final class Reactor implements Listener {
    /** How much farther than the radius counts as gone, so standing on the edge does not repeat. */
    private static final double LEAVE = 2;
    private final Spawner spawner;
    private final Supplier<Settings> settings;
    private final Texts texts;
    private final Clock clock;
    private final Map<String, Set<UUID>> close = new HashMap<>();
    private final Map<UUID, Map<String, Long>> waiting = new HashMap<>();

    public Reactor(Spawner spawner, Supplier<Settings> settings, Texts texts, Clock clock) {
        this.spawner = spawner;
        this.settings = settings;
        this.texts = texts;
        this.clock = clock;
    }

    /** Finds who walked up since the last look. */
    public void look() {
        double radius = settings.get().lookRadius();
        var roles = new HashSet<String>();
        for (var npc : spawner.present()) {
            if (npc.role().pack().reactions().stream().noneMatch(one -> one.on().equals("near"))) continue;
            Entity entity = npc.entity();
            roles.add(npc.role().id());
            Set<UUID> before = close.getOrDefault(npc.role().id(), Set.of());
            var now = new HashSet<UUID>();
            for (Player player : entity.getViewers().values()) {
                if (player.getLevel() != entity.getLevel() || player.isSpectator() || !player.hasPermission(Permissions.USE)) continue;
                boolean known = before.contains(player.getUniqueId());
                double reach = known ? radius + LEAVE : radius;
                if (player.distanceSquared(entity) > reach * reach) continue;
                now.add(player.getUniqueId());
                if (!known) react(player, npc, "near");
            }
            close.put(npc.role().id(), now);
        }
        close.keySet().retainAll(roles);
    }

    public void react(Player player, NpcEntity npc, String on) {
        List<NpcPack.Reaction> all = npc.role().pack().reactions();
        for (int i = 0; i < all.size(); i++) {
            NpcPack.Reaction one = all.get(i);
            if (!one.on().equals(on) || !one.when().matches(clock.instant())) continue;
            var mine = waiting.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
            String key = npc.role().id() + "/" + i;
            long now = clock.millis();
            if (mine.getOrDefault(key, 0L) > now) continue;
            mine.put(key, now + one.cooldown() * 1000L);
            play(npc.entity(), one.play());
            if (!one.sound().isEmpty()) sound(player, npc.entity(), one.sound());
            if (!one.say().isEmpty())
                player.sendMessage(texts.text("menu.say", npc.role().name(), one.say().get(ThreadLocalRandom.current().nextInt(one.say().size()))));
        }
    }

    /** Everyone who sees the role sees it move. */
    private void play(Entity entity, String name) {
        var packet = Animations.packet(name, entity.getId());
        if (packet == null) return;
        for (Player viewer : entity.getViewers().values()) viewer.dataPacket(packet.clone());
    }

    /** Only the player who caused it hears it, from where the role stands. */
    private void sound(Player player, Entity entity, String name) {
        var packet = new PlaySoundPacket();
        packet.name = name;
        packet.x = entity.getFloorX();
        packet.y = entity.getFloorY();
        packet.z = entity.getFloorZ();
        packet.volume = 1;
        packet.pitch = 1;
        player.dataPacket(packet);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        waiting.remove(id);
        close.values().forEach(set -> set.remove(id));
    }
}
