package dev.toka.npc.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.ByteEntityData;
import cn.nukkit.entity.data.IntEntityData;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityPotionEffectEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.potion.Effect;
import dev.toka.npc.look.Look;
import dev.toka.npc.look.Species;

/**
 * A role that looks like a creature. Not one of the entity classes of the core, so it has no AI, drops, trades or
 * interactions; only the network ID makes the client draw the creature.
 */
final class CreatureNpc extends Entity implements NpcEntity {
    private static final String SPECIES = "tokaSpecies";
    private final Role role;

    CreatureNpc(FullChunk chunk, CompoundTag tag, Role role) {
        super(chunk, tag.putString(SPECIES, role.look().species().name()));
        this.role = role;
        EntityRules.dress(this, role);
        Look look = role.look();
        Species species = look.species();
        if (species.variants() > 0) setDataProperty(new IntEntityData(DATA_VARIANT, look.variant()));
        if (species.color()) setDataProperty(new ByteEntityData(DATA_COLOR, look.color()));
        setDataFlag(DATA_FLAGS, DATA_FLAG_BABY, look.baby());
        setDataFlag(DATA_FLAGS, DATA_FLAG_SITTING, look.sitting());
        setDataFlag(DATA_FLAGS, DATA_FLAG_TAMED, look.sitting() && species.tamed());
    }

    /** From the tag, because the core asks for the size before the role is set. */
    private Species species() { return Species.get(namedTag.getString(SPECIES)); }

    @Override public int getNetworkId() { return species().networkId(); }

    @Override public float getWidth() { return species().width(); }

    @Override public float getLength() { return species().width(); }

    @Override public float getHeight() { return species().height(); }

    @Override public Role role() { return role; }

    @Override public String getName() { return role == null ? species().name() : role.name(); }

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
