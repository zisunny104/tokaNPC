package dev.toka.npc.place;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.util.Settings;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** Turns the roles that somebody can see: to the nearest player close by, else back to where they were placed. */
public final class Gaze {
    private final Spawner spawner;
    private final PlacementStore placements;
    private final Supplier<Settings> settings;
    private final Predicate<NpcEntity> busy;

    public Gaze(Spawner spawner, PlacementStore placements, Supplier<Settings> settings, Predicate<NpcEntity> busy) {
        this.spawner = spawner;
        this.placements = placements;
        this.settings = settings;
        this.busy = busy;
    }

    public void turn() {
        double radius = settings.get().lookRadius();
        for (var npc : spawner.present()) {
            Entity entity = npc.entity();
            Placement placement = placements.get(npc.role().id());
            if (placement == null || entity.getViewers().isEmpty() || !npc.role().pack().looksAtPlayer() || busy.test(npc)) continue;
            Player nearest = nearest(entity, radius);
            double yaw = placement.yaw(), pitch = 0;
            if (nearest != null) {
                double height = nearest.y + nearest.getEyeHeight() - entity.y - entity.getEyeHeight() * entity.getScale();
                double[] turn = facing(nearest.x - entity.x, height, nearest.z - entity.z);
                yaw = turn[0];
                pitch = turn[1];
            }
            if (Math.abs(entity.yaw - yaw) > 1 || Math.abs(entity.pitch - pitch) > 1) entity.setRotation(yaw, pitch, yaw);
        }
    }

    private static Player nearest(Entity entity, double radius) {
        Player nearest = null;
        double best = radius * radius;
        for (Player player : entity.getViewers().values()) {
            if (player.getLevel() != entity.getLevel() || player.isSpectator()) continue;
            double distance = player.distanceSquared(entity);
            if (distance <= best) {
                best = distance;
                nearest = player;
            }
        }
        return nearest;
    }

    /** @return yaw from 0 to 360 and pitch from -90 to 90 */
    static double[] facing(double dx, double dy, double dz) {
        double flat = Math.sqrt(dx * dx + dz * dz);
        double yaw = flat < 1e-6 ? 0 : (Math.toDegrees(Math.atan2(-dx, dz)) + 360) % 360;
        return new double[]{yaw, flat < 1e-6 && Math.abs(dy) < 1e-6 ? 0 : -Math.toDegrees(Math.atan2(dy, flat))};
    }
}
