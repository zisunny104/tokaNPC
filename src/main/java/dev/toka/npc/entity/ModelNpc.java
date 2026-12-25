package dev.toka.npc.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityPotionEffectEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.potion.Effect;

/** A role drawn with a model of its own, which the client gets from the resource pack of the role pack. */
public final class ModelNpc extends Entity implements CustomEntity, NpcEntity {
    private static final String MODEL = "tokaModel";
    private final Role role;

    ModelNpc(FullChunk chunk, CompoundTag tag, Role role) {
        super(chunk, tag.putString(MODEL, role.pack().model()));
        this.role = role;
        EntityRules.dress(this, role);
    }

    /** From the tag, because the core asks before the role is set. */
    @Override public EntityDefinition getEntityDefinition() { return Models.definition(namedTag.getString(MODEL)); }

    @Override public int getNetworkId() { return getEntityDefinition().getRuntimeId(); }

    @Override public float getWidth() { return 0.6f; }

    @Override public float getLength() { return 0.6f; }

    @Override public float getHeight() { return 1.8f; }

    @Override public Role role() { return role; }

    @Override public String getName() { return role == null ? "model" : role.name(); }

    @Override public boolean canSaveToStorage() { return false; }

    @Override public boolean attack(EntityDamageEvent source) { return EntityRules.hit(this, source); }

    @Override public boolean onUpdate(int currentTick) { return EntityRules.tick(this); }

    @Override public boolean onInteract(Player player, Item item, Vector3 clickedPos) { return false; }

    @Override public boolean canCollide() { return false; }

    @Override public boolean setMotion(Vector3 motion) { return false; }

    @Override public boolean move(double dx, double dy, double dz) { return false; }

    @Override public void applyEntityCollision(Entity entity) { }

    @Override public void setOnFire(int seconds) { }

    @Override public void addEffect(Effect effect, EntityPotionEffectEvent.Cause cause) { }

    @Override public void kill() { }

    @Override public void close() {
        EntityRules.leave(this);
        super.close();
    }
}
