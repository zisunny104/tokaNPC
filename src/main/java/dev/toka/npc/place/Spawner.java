package dev.toka.npc.place;

import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDespawnEvent;
import cn.nukkit.event.level.ChunkLoadEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Keeps exactly one entity for every role that should be seen and whose chunk is loaded. Never loads a chunk. A role that is
 * there counts by where it is now, because it may have walked or ridden away from its spot; a missing one appears at its spot.
 */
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
    /** The roles of other plugins that got or lost their entity since their owners were last told. */
    private final Set<String> changed = new LinkedHashSet<>();
    private boolean queued, telling;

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
     * @param loaded whether the chunk it is in, or would appear in, is loaded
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

    private boolean ready(Placement placement) { return ready(placement.id(), placement.pack(), pack(placement)); }

    private boolean ready(String id, String pack, PackRegistry.Loaded found) {
        if (found == null && warned.first("pack:" + id)) warn.accept(new Note("log.packMissing", id, pack));
        return found != null;
    }

    private FullChunk chunk(String world, int x, int z) {
        Level level = plugin.getServer().getLevelByName(world);
        FullChunk chunk = level == null ? null : level.getChunkIfLoaded(x, z);
        return chunk == null || chunk.getProvider() == null ? null : chunk;
    }

    /** Closes what should not be there and spawns what is missing. */
    public void check() {
        var wanted = wanted(placements.all(), this::ready, one -> there(one.id()) || chunk(one.world(), one.chunkX(), one.chunkZ()) != null, Instant.now());
        for (var role : owned.all())
            if (ready(role.id(), role.pack(), packs.get(role.pack())) && (there(role.id()) || chunk(role.world(), role.chunkX(), role.chunkZ()) != null)) wanted.add(role.id());
        for (String id : List.copyOf(live.keySet()))
            if (!wanted.contains(id) || !there(id)) close(id);
        for (String id : wanted) if (!live.containsKey(id)) spawn(id);
        tell();
    }

    /** Whether the entity of a role is in a loaded chunk, wherever that is. One whose vehicle is gone hangs in the air and does not count. */
    private boolean there(String id) {
        NpcEntity npc = live(id);
        if (npc == null) return false;
        Entity entity = npc.entity();
        return (entity.riding == null || !entity.riding.closed)
                && chunk(entity.getLevel().getFolderName(), entity.getChunkX(), entity.getChunkZ()) != null;
    }

    /** Tells the owners what became of their roles. What they change meanwhile is told a tick later, so it cannot go round in circles. */
    private void tell() {
        if (telling) return;
        telling = true;
        var now = List.copyOf(changed);
        changed.clear();
        for (String id : now) {
            NpcEntity npc = live(id);
            try {
                owned.tell(id, npc == null ? null : npc.entity());
            } catch (Exception | LinkageError failure) {
                if (warned.first("tell:" + id + failure)) warn.accept(new Note("log.actionFailed", id, failure));
            }
        }
        telling = false;
        if (!changed.isEmpty()) checkSoon();
    }

    private void changed(String id) { if (id.contains(":")) changed.add(id); }

    private void spawn(String id) {
        Owned.Role role = owned.get(id);
        if (role != null) {
            try {
                PackRegistry.Loaded loaded = owned.resolve(role);
                if (loaded != null) spawn(id, chunk(role.world(), role.chunkX(), role.chunkZ()), loaded, new Vector3(role.x(), role.y(), role.z()), role.yaw(), "");
            } catch (IllegalArgumentException unusable) {
                // The pack changed under the owner's fields.
                if (warned.first("owned:" + id + unusable)) warn.accept(new Note("log.spawnFailed", id, Note.of(unusable)));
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
            changed(id);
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
        if (npc == null) return;
        npc.entity().close();
        changed(id);
    }

    /** Builds one role again after its placement changed. */
    public void refresh(String id) {
        close(id);
        check();
    }

    /**
     * Takes the role of another plugin to its new spot. While it rides it stays in its seat, and where that spot is not
     * loaded it goes, until it is: no chunk is loaded for it.
     */
    public void move(String id, Location to) {
        NpcEntity npc = live(id);
        if (npc != null && npc.entity().riding != null) return;
        if (npc != null && npc.entity().getLevel() == to.getLevel() && chunk(to.getLevel().getFolderName(), to.getChunkX(), to.getChunkZ()) != null) {
            npc.entity().setPositionAndRotation(to, to.yaw, 0, to.yaw);
            npc.entity().updateMovement();
        } else refresh(id);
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

    /** A part of a patrol between two of its points, by their numbers; 0 is the spot of the role. */
    public record Stretch(int from, int to) {}

    /**
     * The parts of a patrol where blocks, or a chunk that is not loaded, would stop the role.
     *
     * @param all whether to look at the whole patrol, not only at the way to the last point and home from there
     * @return null when the role is not there, so that its way cannot be measured
     */
    public List<Stretch> blocked(String id, boolean all) {
        NpcEntity npc = live(id);
        if (npc == null) return null;
        var points = route(id);
        var out = new ArrayList<Stretch>();
        for (int from = all ? 0 : Math.max(0, points.size() - 2); from < points.size(); from++) {
            int to = (from + 1) % points.size();
            if (!Walker.clear(npc.entity(), points.get(from), points.get(to))) out.add(new Stretch(from, to));
        }
        return out;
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
        String world = event.getLevel().getFolderName();
        int x = event.getChunk().getX(), z = event.getChunk().getZ();
        if (placements.all().stream().noneMatch(one -> one.chunkX() == x && one.chunkZ() == z && one.world().equalsIgnoreCase(world))
                && owned.all().stream().noneMatch(one -> one.chunkX() == x && one.chunkZ() == z && one.world().equalsIgnoreCase(world))) return;
        checkSoon();
    }

    /** Its chunk was unloaded, or something else closed it; what this class closes itself is no longer in the list by then. */
    @EventHandler public void onDespawn(EntityDespawnEvent event) {
        if (event.getEntity() instanceof NpcEntity npc && npc.role() != null && live.get(npc.role().id()) == npc) checkSoon();
    }

    private void checkSoon() {
        if (queued) return;
        queued = true;
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            queued = false;
            check();
        }, 1);
    }
}
