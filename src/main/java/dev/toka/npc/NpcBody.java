package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityInteractable;
import cn.nukkit.event.entity.EntityDamageByChildEntityEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

/**
 * What both kinds of role entity share: never saved, never hurt, never pushed, and no vanilla logic each tick.
 * The core calls overridden methods while it still constructs the entity, so nothing here may need the role by then.
 */
interface NpcBody extends EntityInteractable {
    /** The role an entity plays. */
    record Role(String placement, NpcPack pack, Look look, String name, String useText) {}

    Role role();

    default Entity entity() { return (Entity) this; }

    @Override default String getInteractButtonText() { return role().useText(); }

    @Override default boolean canDoInteraction() { return true; }

    static NpcBody create(FullChunk chunk, Vector3 at, float yaw, Role role) {
        CompoundTag tag = Entity.getDefaultNBT(at, null, yaw, 0).putFloat("Scale", role.look().shownScale());
        return role.look().species() == null ? new HumanNpc(chunk, tag, role) : new CreatureNpc(chunk, tag, role);
    }

    /** Name, flags and box; called once the entity is constructed. */
    static void dress(Entity entity, Role role) {
        var mode = role.pack().nameMode();
        entity.setNameTag(mode == NpcPack.NameMode.NEVER ? "" : role.name());
        entity.setNameTagVisible(mode != NpcPack.NameMode.NEVER);
        entity.setNameTagAlwaysVisible(mode == NpcPack.NameMode.ALWAYS);
        entity.setDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_HAS_COLLISION, false);
        entity.noClip = true;
        entity.recalculateBoundingBox(true);
    }

    /** The tick of a role: only sends a movement or turn that happened. The core needs justCreated cleared to follow chunk borders. */
    static boolean tick(Entity entity) {
        if (!entity.closed) {
            entity.justCreated = false;
            entity.updateMovement();
        }
        return false;
    }

    /** A hit by a player counts as a click and passes the same checks of other plugins. Always false: nothing is hurt. */
    static boolean hit(Entity entity, EntityDamageEvent source) {
        if (!entity.closed && !source.isCancelled() && source.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && source instanceof EntityDamageByEntityEvent hit && !(source instanceof EntityDamageByChildEntityEvent)
                && hit.getDamager() instanceof Player player)
            entity.getServer().getPluginManager().callEvent(
                    new PlayerInteractEntityEvent(player, entity, player.getInventory().getItemInHand(), entity.getPosition()));
        return false;
    }
}
