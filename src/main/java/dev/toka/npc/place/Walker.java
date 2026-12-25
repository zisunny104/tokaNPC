package dev.toka.npc.place;

import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import dev.toka.npc.entity.Poses;

import java.util.HashMap;
import java.util.List;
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

    /** The roles that have a route, moving or not. */
    private final Map<Entity, Route> patrols = new HashMap<>();

    boolean walking(Entity entity) { return walking.containsKey(entity); }

    /** Whether it is moving now, so that nothing else turns it. */
    boolean moving(Entity entity) { return walking.containsKey(entity) || patrols.containsKey(entity) && !held(entity) && patrols.get(entity).ahead() != null; }

    /** Keeps a role on its route; an empty or unchanged one needs no care. */
    void patrol(Entity entity, List<Route.Point> points) {
        if (points.size() < 2) patrols.remove(entity);
        else if (!patrols.containsKey(entity) || !patrols.get(entity).points().equals(points)) patrols.put(entity, new Route(points));
    }

    /** It stops for a player close by, and while it sits or sleeps. */
    private static boolean held(Entity entity) {
        if (Poses.asleep(entity) || entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SITTING)) return true;
        for (var player : entity.getViewers().values())
            if (!player.isSpectator() && player.getLevel() == entity.getLevel() && player.distanceSquared(entity) <= 6.25) return true;
        return false;
    }

    /** A straight line that the body can take, with a step of half a block allowed for slopes. */
    static boolean clear(Entity entity, Route.Point from, Route.Point to) {
        double dx = to.x() - from.x(), dy = to.y() - from.y(), dz = to.z() - from.z();
        int parts = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.25) + 1;
        for (int i = 1; i <= parts; i++)
            if (!passable(entity, from.x() + dx * i / parts, from.y() + dy * i / parts, from.z() + dz * i / parts)) return false;
        return true;
    }

    private static boolean passable(Entity entity, double x, double y, double z) {
        Level level = entity.getLevel();
        double half = entity.getWidth() / 2;
        if (!level.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) return false;
        var body = new SimpleAxisAlignedBB(x - half, y + 0.6, z - half, x + half, y + Math.max(0.7, entity.getHeight()), z + half);
        return level.getCollisionCubes(entity, body, false).length == 0;
    }

    /** Walks one small circle, to whichever side has room; does nothing where neither has. */
    void spin(Entity entity) {
        if (walking.containsKey(entity) || patrols.containsKey(entity) || Poses.asleep(entity)) return;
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
        for (var each = patrols.entrySet().iterator(); each.hasNext(); ) {
            var one = each.next();
            Entity entity = one.getKey();
            if (entity.closed) {
                each.remove();
                continue;
            }
            // Nobody to see it: stands where it is.
            if (entity.getViewers().isEmpty() || held(entity)) continue;
            Route route = one.getValue();
            double[] to = route.ahead();
            if (to != null) {
                if (!passable(entity, to[0], to[1], to[2])) continue;
                entity.setPosition(new Vector3(to[0], to[1], to[2]));
                entity.setRotation(to[3], 0, to[3]);
                entity.updateMovement();
            }
            route.advance();
        }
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
