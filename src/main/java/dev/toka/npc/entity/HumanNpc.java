package dev.toka.npc.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityHuman;
import cn.nukkit.entity.data.Skin;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityPotionEffectEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.potion.Effect;

import java.nio.charset.StandardCharsets;

/** A role that looks like a player. */
final class HumanNpc extends EntityHuman implements NpcEntity {
    private final Role role;

    HumanNpc(FullChunk chunk, CompoundTag tag, Role role) {
        super(chunk, withSkin(tag, role.look().skin()));
        this.role = role;
        // The core built its own copy from the tag; all roles of a pack share one instead.
        setSkin(role.look().skin());
        namedTag.remove("Skin");
        EntityRules.dress(this, role);
        if (role.look().hand() != null) getInventory().setItemInHand(role.look().hand().clone());
        role.look().armor().forEach((slot, item) -> getInventory().setArmorItem(slot, item.clone()));
    }

    /** The core reads the skin while it constructs the entity and fails without one. */
    private static CompoundTag withSkin(CompoundTag tag, Skin skin) {
        return tag.putCompound("Skin", new CompoundTag()
                .putByteArray("Data", skin.getSkinData().data)
                .putInt("SkinImageWidth", skin.getSkinData().width)
                .putInt("SkinImageHeight", skin.getSkinData().height)
                .putString("ModelId", skin.getSkinId())
                .putByteArray("SkinResourcePatch", skin.getSkinResourcePatch().getBytes(StandardCharsets.UTF_8))
                .putByteArray("GeometryData", skin.getGeometryData().getBytes(StandardCharsets.UTF_8))
                .putString("ArmSize", skin.getArmSize()));
    }

    @Override public Role role() { return role; }

    /** Always true: clean-ups remove creatures without a name. */
    @Override public boolean hasCustomName() { return true; }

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
