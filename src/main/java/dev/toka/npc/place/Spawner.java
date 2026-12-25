package dev.toka.npc.place;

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
import dev.toka.npc.util.NameStyle;
import dev.toka.npc.util.Note;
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
    private final Texts texts;
    private final Consumer<Note> warn;
    private final Supplier<NameStyle> style;
    private final Map<String, NpcEntity> live = new HashMap<>();
    private final Owned owned;
    private final WarnOnce warned = new WarnOnce();
    private boolean queued;

    public Spawner(Plugin plugin, PackRegistry packs, PlacementStore placements, Texts texts, Consumer<Note> warn, Supplier<NameStyle> style, Owned owned) {
        this.plugin = plugin;
        this.packs = packs;
        this.placements = placements;
        this.texts = texts;
        this.warn = warn;
        this.style = style;
        this.owned = owned;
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

    private FullChunk chunk(String world, int x, int z) {
        Level level = plugin.getServer().getLevelByName(world);
        FullChunk chunk = level == null ? null : level.getChunkIfLoaded(x, z);
        return chunk == null || chunk.getProvider() == null ? null : chunk;
    }

    /** Closes what should not be there and spawns what is missing. */
    public void check() {
        var wanted = wanted(placements.all(), this::ready, one -> chunk(one.world(), one.chunkX(), one.chunkZ()) != null, Instant.now());
        for (var role : owned.all())
            if (chunk(role.world(), role.chunkX(), role.chunkZ()) != null) wanted.add(role.id());
        for (String id : List.copyOf(live.keySet())) {
            if (!wanted.contains(id)) close(id);
            else if (live.get(id).entity().closed) live.remove(id);
        }
        for (String id : wanted) if (!live.containsKey(id)) spawn(id);
    }

    private void spawn(String id) {
        Owned.Role role = owned.get(id);
        if (role != null) {
            try {
                PackRegistry.Loaded loaded = owned.resolve(role);
                if (loaded != null) spawn(id, chunk(role.world(), role.chunkX(), role.chunkZ()), loaded, new Vector3(role.x(), role.y(), role.z()), role.yaw(), "");
            } catch (IllegalArgumentException unusable) {
                // The pack changed under the owner's fields.
                if (warned.first("owned:" + id + unusable)) warn.accept(new Note("log.spawnFailed", id, unusable));
            }
            return;
        }
        Placement placement = placements.get(id);
        PackRegistry.Loaded loaded = placement == null ? null : pack(placement);
        if (loaded != null) spawn(id, chunk(placement.world(), placement.chunkX(), placement.chunkZ()), loaded,
                new Vector3(placement.x(), placement.y(), placement.z()), placement.yaw(), placement.name());
    }

    private void spawn(String id, FullChunk chunk, PackRegistry.Loaded loaded, Vector3 at, float yaw, String renamed) {
        if (chunk == null) return;
        String name = loaded.pack().display(renamed, style.get());
        String use = loaded.pack().useText().isEmpty() ? texts.text("menu.use") : loaded.pack().useText();
        var role = new NpcEntity.Role(id, loaded.pack(), loaded.look(), name, use);
        try {
            NpcEntity npc = NpcEntity.create(chunk, at, yaw, role);
            if (npc.entity().closed) return;
            live.put(id, npc);
            npc.entity().spawnToAll();
        } catch (RuntimeException | LinkageError failure) {
            NpcEntity npc = live.remove(id);
            if (npc != null) npc.entity().close();
            // A half constructed entity is already in the chunk; its role is not set yet, or this one.
            for (Entity entity : List.copyOf(chunk.getEntities().values()))
                if (entity instanceof NpcEntity stray && (stray.role() == null || stray.role() == role)) entity.close();
            if (warned.first("spawn:" + id + failure)) warn.accept(new Note("log.spawnFailed", id, failure));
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

    /** The direction a role was placed to face. */
    public double homeYaw(String id) {
        Owned.Role role = owned.get(id);
        if (role != null) return role.yaw();
        Placement placement = placements.get(id);
        return placement == null ? 0 : placement.yaw();
    }

    /** The patrol of a placed role with its home first; empty when it stands still. */
    List<Route.Point> route(String id) {
        Placement placement = placements.get(id);
        if (placement == null) return List.of();
        var points = Route.read(placement.extra().get("path"));
        if (points.isEmpty()) return List.of();
        points.add(0, new Route.Point(placement.x(), placement.y(), placement.z(), 0));
        return points;
    }

    /** The entity of a role, or null while it is not there. */
    public NpcEntity live(String id) {
        NpcEntity npc = live.get(id);
        return npc == null || npc.entity().closed ? null : npc;
    }

    /** All role entities that are there now. */
    public List<NpcEntity> present() { return live.values().stream().filter(npc -> !npc.entity().closed).toList(); }

    /** The chunk is not ready during the event, so the check comes a tick later, once for all chunks of that tick. */
    @EventHandler public void onChunkLoad(ChunkLoadEvent event) {
        if (queued) return;
        String world = event.getLevel().getFolderName();
        int x = event.getChunk().getX(), z = event.getChunk().getZ();
        if (placements.all().stream().noneMatch(one -> one.chunkX() == x && one.chunkZ() == z && one.world().equalsIgnoreCase(world))
                && owned.all().stream().noneMatch(one -> one.chunkX() == x && one.chunkZ() == z && one.world().equalsIgnoreCase(world))) return;
        queued = true;
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            queued = false;
            check();
        }, 1);
    }
}
