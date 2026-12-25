package dev.toka.npc.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.entity.EntityDamageByChildEntityEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import dev.toka.npc.pack.NpcPack;

/**
 * The behaviour both kinds of role entity share. They have different core classes above them, and what those define wins
 * over a default method, so each kind overrides the methods itself and calls these.
 */
final class EntityRules {
    private EntityRules() {}

    /** Name, flags and box; called once the entity is constructed. */
    static void dress(Entity entity, NpcEntity.Role role) {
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

    /** Off its seat before it is closed: the core leaves a closed entity among the passengers, and clients go on drawing it. */
    static void leave(Entity entity) {
        Entity vehicle = entity.riding;
        if (entity.closed || vehicle == null) return;
        // The core puts the entity where the vehicle is, which must not load a chunk again.
        if (!vehicle.closed && vehicle.getLevel().isChunkLoaded(vehicle.getChunkX(), vehicle.getChunkZ())) vehicle.dismountEntity(entity);
        // Another plugin may have refused the exit.
        vehicle.passengers.remove(entity);
        entity.riding = null;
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
