package dev.toka.npc.place;

import cn.nukkit.entity.Entity;
import cn.nukkit.level.Location;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.pack.PackRegistry;

import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * The roles that other plugins placed. Their settings live in the owning plugin: nothing here is saved, and they are gone when
 * the owner is disabled. An ID is the owner's name, a colon and the owner's own key, so it never meets the ID of a placement.
 */
public final class Owned {
    /** What an owner may say itself; the appearance always comes from the pack. */
    public static final Set<String> OVERRIDES = Set.of("title", "name", "name-visible", "look-at-player", "greeting", "use-text", "click", "buttons", "reactions");

    /**
     * @param owner     name of the plugin
     * @param overrides fields of npc.yml that replace those of the pack
     */
    public record Role(String id, String owner, String pack, String world, double x, double y, double z, float yaw, Map<String, Object> overrides) {
        int chunkX() { return (int) Math.floor(x) >> 4; }

        int chunkZ() { return (int) Math.floor(z) >> 4; }
    }

    private final PackRegistry packs;
    private final Supplier<ZoneId> zone;
    private final Map<String, Role> roles = new TreeMap<>();
    /** By the part of the IDs before the colon. */
    private final Map<String, BiConsumer<String, Entity>> watchers = new HashMap<>();

    public Owned(PackRegistry packs, Supplier<ZoneId> zone) {
        this.packs = packs;
        this.zone = zone;
    }

    public static String id(Plugin owner, String key) {
        Objects.requireNonNull(owner, "owner");
        if (key == null || !key.matches("[a-z0-9][a-z0-9-]{0,39}")) throw new IllegalArgumentException("Invalid key: " + key);
        return prefix(owner) + ":" + key;
    }

    private static String prefix(Plugin owner) { return owner.getName().toLowerCase(Locale.ROOT); }

    /** @param watcher gets the key and the new entity of a role of this owner, or null when it has none now; null stops it */
    public void watch(Plugin owner, BiConsumer<String, Entity> watcher) {
        if (watcher == null) watchers.remove(prefix(owner));
        else watchers.put(prefix(owner), watcher);
    }

    /** Tells the owner of a role about its entity; may throw whatever the owner throws. */
    void tell(String id, Entity entity) {
        int colon = id.indexOf(':');
        var watcher = watchers.get(id.substring(0, colon));
        if (watcher != null) watcher.accept(id.substring(colon + 1), entity);
    }

    /** Adds or replaces a role. Throws IllegalArgumentException when the pack or an override cannot be used. */
    public String put(Plugin owner, String key, String pack, Location at, Map<String, ?> overrides) {
        String id = id(owner, key);
        var copy = new LinkedHashMap<String, Object>();
        if (overrides != null) copy.putAll(overrides);
        if (!OVERRIDES.containsAll(copy.keySet())) throw new IllegalArgumentException("Unknown override: " + copy.keySet());
        var role = new Role(id, owner.getName(), pack, at.getLevel().getFolderName(), at.x, at.y, at.z, (float) at.yaw, copy);
        if (resolve(role) == null) throw new IllegalArgumentException("Unknown pack: " + pack);
        roles.put(id, role);
        return id;
    }

    /** Moves a role that exists; false when it does not. */
    public boolean move(String id, Location to) {
        Role old = roles.get(id);
        if (old == null) return false;
        roles.put(id, new Role(id, old.owner(), old.pack(), to.getLevel().getFolderName(), to.x, to.y, to.z, (float) to.yaw, old.overrides()));
        return true;
    }

    public boolean remove(String id) { return roles.remove(id) != null; }

    /** @return the IDs that were removed */
    public List<String> drop(Plugin owner) {
        var gone = roles.values().stream().filter(role -> role.owner().equals(owner.getName())).map(Role::id).toList();
        gone.forEach(roles::remove);
        watchers.remove(prefix(owner));
        return gone;
    }

    public Role get(String id) { return roles.get(id); }

    public Collection<Role> all() { return List.copyOf(roles.values()); }

    /**
     * The pack of a role with the owner's fields in it, or null when the pack is missing.
     *
     * @throws IllegalArgumentException when the result is not a valid pack
     */
    public PackRegistry.Loaded resolve(Role role) {
        return packs.variant(role.pack(), role.overrides(), zone.get());
    }
}
