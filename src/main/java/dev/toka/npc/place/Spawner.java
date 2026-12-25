package dev.toka.npc.place;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.level.ChunkLoadEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;
import dev.toka.npc.util.WarnOnce;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Keeps exactly one entity for every placement that should be seen and whose chunk is loaded. Never loads a chunk. */
public final class Spawner implements Listener {
    private final Plugin plugin;
    private final PackRegistry packs;
    private final PlacementStore placements;
    private final Supplier<Settings> settings;
    private final Texts texts;
    private final Consumer<Note> warn;
    private final Map<String, NpcEntity> live = new HashMap<>();
    private final WarnOnce warned = new WarnOnce();
    private boolean queued;

    public Spawner(Plugin plugin, PackRegistry packs, PlacementStore placements, Supplier<Settings> settings, Texts texts, Consumer<Note> warn) {
        this.plugin = plugin;
        this.packs = packs;
        this.placements = placements;
        this.settings = settings;
        this.texts = texts;
        this.warn = warn;
    }

    /**
     * The IDs that should have an entity now.
     *
     * @param ready  whether the pack of a placement can be used
     * @param loaded whether its chunk is loaded
     */
    static Set<String> wanted(Collection<Placement> all, Predicate<Placement> ready, Predicate<Placement> loaded, Instant now) {
        var out = new TreeSet<String>();
        for (Placement one : all)
            if (!one.hidden() && one.when() != null && one.when().matches(now) && ready.test(one) && loaded.test(one)) out.add(one.id());
        return out;
    }

    /** The pack of a placement, or null when it is missing or another pack took its ID. */
    public PackRegistry.Loaded pack(Placement placement) {
        PackRegistry.Loaded found = packs.get(placement.pack());
        return found != null && found.pack().identity().uuid().equals(placement.packUuid()) ? found : null;
    }

    private boolean ready(Placement placement) {
        if (pack(placement) != null) return true;
        if (warned.first("pack:" + placement.id())) warn.accept(new Note("log.packMissing", placement.id(), placement.pack()));
        return false;
    }

    private FullChunk chunk(Placement placement) {
        Level level = plugin.getServer().getLevelByName(placement.world());
        FullChunk chunk = level == null ? null : level.getChunkIfLoaded(placement.chunkX(), placement.chunkZ());
        return chunk == null || chunk.getProvider() == null ? null : chunk;
    }

    /** Closes what should not be there and spawns what is missing. */
    public void check() {
        var wanted = wanted(placements.all(), this::ready, one -> chunk(one) != null, Instant.now());
        for (String id : List.copyOf(live.keySet())) {
            if (!wanted.contains(id)) close(id);
            else if (live.get(id).entity().closed) live.remove(id);
        }
        for (String id : wanted) if (!live.containsKey(id)) spawn(placements.get(id));
    }

    private void spawn(Placement placement) {
        FullChunk chunk = chunk(placement);
        PackRegistry.Loaded loaded = pack(placement);
        if (chunk == null || loaded == null) return;
        String name = placement.name().isEmpty() ? loaded.pack().name() : placement.name();
        String use = loaded.pack().useText().isEmpty() ? texts.text("menu.use") : loaded.pack().useText();
        var role = new NpcEntity.Role(placement.id(), loaded.pack(), loaded.look(), name, use);
        try {
            NpcEntity npc = NpcEntity.create(chunk, new Vector3(placement.x(), placement.y(), placement.z()), placement.yaw(), role);
            if (npc.entity().closed) return;
            live.put(placement.id(), npc);
            npc.entity().spawnToAll();
        } catch (RuntimeException | LinkageError failure) {
            NpcEntity npc = live.remove(placement.id());
            if (npc != null) npc.entity().close();
            // A half constructed entity is already in the chunk.
            for (Entity entity : List.copyOf(chunk.getEntities().values()))
                if (entity instanceof NpcEntity stray && !live.containsValue(stray)) entity.close();
            if (warned.first("spawn:" + placement.id() + failure)) warn.accept(new Note("log.spawnFailed", placement.id(), failure));
        }
    }

    private void close(String id) {
        NpcEntity npc = live.remove(id);
        if (npc != null) npc.entity().close();
    }

    /** Builds one role again after its placement changed. */
    public void refresh(String id) {
        close(id);
        check();
    }

    /** Builds every role again after packs or settings were read. */
    public void refreshAll() {
        warned.clear();
        closeAll();
        check();
    }

    public void closeAll() { List.copyOf(live.keySet()).forEach(this::close); }

    /** The entity of a placement, or null while it is not there. */
    public NpcEntity live(String id) {
        NpcEntity npc = live.get(id);
        return npc == null || npc.entity().closed ? null : npc;
    }

    public int count() { return (int) live.values().stream().filter(npc -> !npc.entity().closed).count(); }

    /** The chunk is not ready during the event, so the check comes a tick later, once for all chunks of that tick. */
    @EventHandler public void onChunkLoad(ChunkLoadEvent event) {
        if (queued) return;
        String world = event.getLevel().getFolderName();
        int x = event.getChunk().getX(), z = event.getChunk().getZ();
        if (placements.all().stream().noneMatch(one -> one.chunkX() == x && one.chunkZ() == z && one.world().equalsIgnoreCase(world))) return;
        queued = true;
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            queued = false;
            check();
        }, 1);
    }

    /** Turns the roles that somebody can see: to the nearest player close by, else back to where they were placed. */
    public void look() {
        double radius = settings.get().lookRadius();
        for (var entry : live.entrySet()) {
            Entity entity = entry.getValue().entity();
            if (entity.closed || entity.getViewers().isEmpty() || !entry.getValue().role().pack().looksAtPlayer()) continue;
            Player nearest = null;
            double best = radius * radius;
            for (Player player : entity.getViewers().values()) {
                if (player.getLevel() != entity.getLevel() || player.isSpectator()) continue;
                double distance = player.distanceSquared(entity);
                if (distance <= best) {
                    best = distance;
                    nearest = player;
                }
            }
            Placement placement = placements.get(entry.getKey());
            if (placement == null) continue;
            double yaw = placement.yaw(), pitch = 0;
            if (nearest != null) {
                double height = nearest.y + nearest.getEyeHeight() - entity.y - entity.getEyeHeight() * entity.getScale();
                double[] turn = facing(nearest.x - entity.x, height, nearest.z - entity.z);
                yaw = turn[0];
                pitch = turn[1];
            }
            if (Math.abs(entity.yaw - yaw) > 1 || Math.abs(entity.pitch - pitch) > 1) entity.setRotation(yaw, pitch, yaw);
        }
    }

    /** @return yaw from 0 to 360 and pitch from -90 to 90 */
    static double[] facing(double dx, double dy, double dz) {
        double flat = Math.sqrt(dx * dx + dz * dz);
        double yaw = flat < 1e-6 ? 0 : (Math.toDegrees(Math.atan2(-dx, dz)) + 360) % 360;
        return new double[]{yaw, flat < 1e-6 && Math.abs(dy) < 1e-6 ? 0 : -Math.toDegrees(Math.atan2(dy, flat))};
    }
}
