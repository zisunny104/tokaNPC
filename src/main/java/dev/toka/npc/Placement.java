package dev.toka.npc;

import java.util.Map;
import java.util.UUID;

/**
 * One role placed in a world.
 *
 * @param when     when it is there; null when the rule in the file cannot be read, then it stays away
 * @param whenText the rule as written
 * @param extra    fields this version does not use, written back unchanged
 */
record Placement(String id, String pack, UUID packUuid, String world, double x, double y, double z, float yaw,
                 boolean hidden, String name, Schedule when, Map<String, Object> whenText, Map<String, Object> extra) {
    int chunkX() { return (int) Math.floor(x) >> 4; }

    int chunkZ() { return (int) Math.floor(z) >> 4; }

    Placement at(String world, double x, double y, double z, float yaw) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, name, when, whenText, extra);
    }

    Placement hidden(boolean value) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, value, name, when, whenText, extra);
    }

    Placement named(String value) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, value, when, whenText, extra);
    }

    Placement packed(NpcPack value) {
        return new Placement(id, value.id(), value.identity().uuid(), world, x, y, z, yaw, hidden, name, when, whenText, extra);
    }

    Placement during(Schedule rule) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, name, rule, rule.source(), extra);
    }
}
