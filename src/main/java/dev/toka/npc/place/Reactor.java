package dev.toka.npc.place;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.math.Vector3;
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

/** Plays the reactions of the roles: when a player walks up, on a click, and now and then on their own. */
public final class Reactor implements Listener {
    /** How much farther than the radius counts as gone, so standing on the edge does not repeat. */
    private static final double LEAVE = 2;
    private final Spawner spawner;
    private final Supplier<Settings> settings;
    private final Texts texts;
    private final Clock clock;
    private final Map<String, Set<UUID>> close = new HashMap<>();
    private final Map<UUID, Map<String, Long>> waiting = new HashMap<>();
    private final Map<String, Long> next = new HashMap<>();
    private final Map<Entity, Walk> walking = new HashMap<>();

    /** Where a walk began. */
    private static final class Walk {
        final double x, y, z, yaw;
        final boolean sat;
        int tick;

        Walk(double x, double y, double z, double yaw, boolean sat) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.sat = sat;
        }
    }

    public Reactor(Spawner spawner, Supplier<Settings> settings, Texts texts, Clock clock) {
        this.spawner = spawner;
        this.settings = settings;
        this.texts = texts;
        this.clock = clock;
    }

    /** Finds who walked up since the last look, and whose turn it is to do something on its own. */
    public void look() {
        double radius = settings.get().lookRadius();
        var roles = new HashSet<String>();
        for (var npc : spawner.present()) {
            idle(npc);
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
            if (mine.getOrDefault(key, 0L) > now || ThreadLocalRandom.current().nextInt(100) >= one.chance()) continue;
            mine.put(key, now + one.cooldown() * 1000L);
            play(npc, one.play());
            if (!one.sound().isEmpty()) sound(player, npc.entity(), one.sound());
            if (!one.say().isEmpty())
                player.sendMessage(texts.text("menu.say", npc.role().name(), one.say().get(ThreadLocalRandom.current().nextInt(one.say().size()))));
            return;
        }
    }

    /** The pause varies by half, so roles do not move in step. */
    private void idle(NpcEntity npc) {
        if (npc.entity().getViewers().isEmpty()) return;
        List<NpcPack.Reaction> all = npc.role().pack().reactions();
        for (int i = 0; i < all.size(); i++) {
            NpcPack.Reaction one = all.get(i);
            if (!one.on().equals("idle") || !one.when().matches(clock.instant())) continue;
            String key = npc.role().id() + "/" + i;
            long now = clock.millis(), pause = (long) (one.cooldown() * 1000L * (0.5 + ThreadLocalRandom.current().nextDouble()));
            Long due = next.putIfAbsent(key, now + pause);
            if (due == null || due > now) continue;
            next.put(key, now + pause);
            if (ThreadLocalRandom.current().nextInt(100) < one.chance()) play(npc, one.play());
        }
    }

    /** Whether a role is walking, so that nothing else turns it meanwhile. */
    public boolean busy(NpcEntity npc) { return walking.containsKey(npc.entity()); }

    /** Moves the walking roles; every tick. */
    public void step() {
        for (var each = walking.entrySet().iterator(); each.hasNext(); ) {
            var walk = each.next();
            Entity entity = walk.getKey();
            Walk from = walk.getValue();
            if (entity.closed) {
                each.remove();
                continue;
            }
            int tick = ++from.tick;
            double[] to = Spin.at(from.x, from.z, from.yaw, tick);
            entity.setPosition(new Vector3(to[0], from.y, to[1]));
            entity.setRotation(to[2], 0, to[2]);
            entity.updateMovement();
            if (tick >= Spin.TICKS) {
                if (from.sat) entity.setDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING, true);
                each.remove();
            }
        }
    }

    private void walk(Entity entity) {
        if (walking.containsKey(entity)) return;
        boolean sat = entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING);
        if (sat) entity.setDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING, false);
        walking.put(entity, new Walk(entity.x, entity.y, entity.z, entity.yaw, sat));
    }

    /** Everyone who sees the role sees it move. */
    private void play(NpcEntity npc, String name) {
        Entity entity = npc.entity();
        if (name.equals("spin")) {
            walk(entity);
            return;
        }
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
