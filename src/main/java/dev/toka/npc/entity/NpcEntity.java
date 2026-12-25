package dev.toka.npc.entity;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityInteractable;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import dev.toka.npc.look.Look;
import dev.toka.npc.pack.NpcPack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What both kinds of role entity share: never saved, never hurt, never pushed, and no vanilla logic each tick.
 * The core calls overridden methods while it still constructs the entity, so nothing here may need the role by then.
 */
public interface NpcEntity extends EntityInteractable {
    /**
     * The role an entity plays.
     *
     * @param id what the menus, the events and the callbacks (npc.id) know it by: the ID of its placement, or owner:key for
     *           a role of another plugin
     */
    record Role(String id, NpcPack pack, Look look, String name, String useText) {}

    Role role();

    default Entity entity() { return (Entity) this; }

    /** The values every callback gets about the role. */
    default Map<String, String> about() {
        var out = new LinkedHashMap<String, String>();
        out.put("npc.id", role().id());
        out.put("npc.pack", role().pack().id());
        out.put("npc.world", entity().getLevel().getFolderName());
        out.put("npc.x", String.valueOf(entity().x));
        out.put("npc.y", String.valueOf(entity().y));
        out.put("npc.z", String.valueOf(entity().z));
        return out;
    }

    @Override default String getInteractButtonText() { return role().useText(); }

    @Override default boolean canDoInteraction() { return true; }

    static NpcEntity create(FullChunk chunk, Vector3 at, float yaw, Role role) {
        CompoundTag tag = Entity.getDefaultNBT(at, null, yaw, 0).putFloat("Scale", role.look().shownScale());
        if (Models.definition(role.pack().model()) != null) return new ModelNpc(chunk, tag, role);
        return role.look().species() == null ? new HumanNpc(chunk, tag, role) : new CreatureNpc(chunk, tag, role);
    }
}
