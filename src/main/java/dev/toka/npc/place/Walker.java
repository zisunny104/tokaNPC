package dev.toka.npc.place;

import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import dev.toka.npc.entity.Poses;

import java.util.HashMap;
import java.util.Map;

/** Moves roles that are walking, and never into blocks or off their floor. */
final class Walker {
    private static final class Walk {
        final double x, y, z, yaw;
        final int side;
        final boolean sat;
        int tick;

        Walk(Entity from, int side, boolean sat) {
            x = from.x;
            y = from.y;
            z = from.z;
            yaw = from.yaw;
            this.side = side;
            this.sat = sat;
        }
    }

    private final Map<Entity, Walk> walking = new HashMap<>();

    boolean walking(Entity entity) { return walking.containsKey(entity); }

    /** Walks one small circle, to whichever side has room; does nothing where neither has. */
    void spin(Entity entity) {
        if (walking.containsKey(entity) || Poses.asleep(entity)) return;
        Spin.Free free = (x, z) -> free(entity, x, entity.y, z);
        int side = Spin.fits(entity.x, entity.z, entity.yaw, 1, free) ? 1 : Spin.fits(entity.x, entity.z, entity.yaw, -1, free) ? -1 : 0;
        if (side == 0) return;
        boolean sat = entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING);
        if (sat) entity.setDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING, false);
        walking.put(entity, new Walk(entity, side, sat));
    }

    /** Whether the body fits there with something under it. An unloaded chunk is not looked into. */
    static boolean free(Entity entity, double x, double y, double z) {
        Level level = entity.getLevel();
        double half = entity.getWidth() / 2;
        if (!level.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) return false;
        var body = new SimpleAxisAlignedBB(x - half, y + 0.05, z - half, x + half, y + entity.getHeight(), z + half);
        var floor = new SimpleAxisAlignedBB(x - half, y - 0.5, z - half, x + half, y - 0.01, z + half);
        return level.getCollisionCubes(entity, body, false).length == 0 && level.getCollisionCubes(entity, floor, false).length > 0;
    }

    void step() {
        for (var each = walking.entrySet().iterator(); each.hasNext(); ) {
            var walk = each.next();
            Entity entity = walk.getKey();
            Walk from = walk.getValue();
            if (entity.closed) {
                each.remove();
                continue;
            }
            int tick = ++from.tick;
            double[] to = Spin.at(from.x, from.z, from.yaw, from.side, tick);
            entity.setPosition(new Vector3(to[0], from.y, to[1]));
            entity.setRotation(to[2], 0, to[2]);
            entity.updateMovement();
            if (tick >= Spin.TICKS) {
                if (from.sat) entity.setDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING, true);
                each.remove();
            }
        }
    }
}
