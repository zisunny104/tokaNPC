package dev.toka.npc.entity;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.IntPositionEntityData;
import dev.toka.npc.look.Species;
import dev.toka.npc.pack.NpcPack;

import java.time.Instant;

/** Puts a role into the pose its pack asks for at this time. A pose a role cannot take leaves it standing. */
public final class Poses {
    private Poses() {}

    /** The name of the first pose whose time it is, or stand. */
    public static String current(NpcPack pack, Instant now) {
        for (var pose : pack.poses()) if (pose.when().matches(now)) return pose.name();
        return "stand";
    }

    /** Changes only entity data, so nothing is rebuilt; unchanged values are not sent again. */
    public static void apply(NpcEntity npc, Instant now) {
        String pose = current(npc.role().pack(), now);
        Entity entity = npc.entity();
        Species species = npc.role().look().species();
        boolean sit = pose.equals("sit") && species != null && species.sits();
        flag(entity, Entity.DATA_FLAG_SITTING, sit);
        if (species != null) flag(entity, Entity.DATA_FLAG_TAMED, sit && species.tamed());
        flag(entity, Entity.DATA_FLAG_SNEAKING, pose.equals("sneak"));
        boolean sleep = pose.equals("sleep");
        if (species != null) flag(entity, Entity.DATA_FLAG_SLEEPING, sleep);
        else if (sleep != asleep(entity)) {
            // A player model lies down the way a player in a bed does.
            if (sleep) entity.setDataProperty(new IntPositionEntityData(Entity.DATA_PLAYER_BED_POSITION, entity.getFloorX(), entity.getFloorY(), entity.getFloorZ()));
            entity.setDataFlag(Entity.DATA_PLAYER_FLAGS, 1, sleep);
        }
    }

    /** Whether a role lies asleep, so that it neither turns nor walks. */
    public static boolean asleep(Entity entity) {
        return entity.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_SLEEPING) || entity.getDataFlag(Entity.DATA_PLAYER_FLAGS, 1);
    }

    private static void flag(Entity entity, int flag, boolean on) {
        if (entity.getDataFlag(Entity.DATA_FLAGS, flag) != on) entity.setDataFlag(Entity.DATA_FLAGS, flag, on);
    }
}
