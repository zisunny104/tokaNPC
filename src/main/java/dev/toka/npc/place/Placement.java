package dev.toka.npc.place;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.util.Schedule;

import java.util.Map;
import java.util.UUID;

/**
 * One role placed in a world.
 *
 * @param when     when it is there; null when the rule in the file cannot be read, then it stays away
 * @param whenText the rule as written
 * @param extra    fields this version does not use, written back unchanged
 */
public record Placement(String id, String pack, UUID packUuid, String world, double x, double y, double z, float yaw,
                        boolean hidden, String name, Schedule when, Map<String, Object> whenText, Map<String, Object> extra) {
    int chunkX() { return (int) Math.floor(x) >> 4; }

    int chunkZ() { return (int) Math.floor(z) >> 4; }

    /** At another position or facing another way. Its patrol moves along by as much; one in another world leads nowhere and is dropped. */
    public Placement at(String world, double x, double y, double z, float yaw) {
        var next = extra;
        if (!path().isEmpty() && !world.equalsIgnoreCase(this.world)) {
            next = new LinkedHashMap<>(extra);
            next.remove("path");
        } else if (!path().isEmpty() && (x != this.x || y != this.y || z != this.z)) {
            next = new LinkedHashMap<>(extra);
            next.put("path", path().stream().map(point -> Route.shifted(point, x - this.x, y - this.y, z - this.z)).toList());
        }
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, name, when, whenText, next);
    }

    public Placement hidden(boolean value) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, value, name, when, whenText, extra);
    }

    public Placement named(String value) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, value, when, whenText, extra);
    }

    public Placement packed(NpcPack value) {
        return new Placement(id, value.id(), value.identity().uuid(), world, x, y, z, yaw, hidden, name, when, whenText, extra);
    }

    /** The points of its patrol, as npcs.yml keeps them. */
    public List<?> path() { return extra.get("path") instanceof List<?> points ? points : List.of(); }

    /** The points of its patrol that can be read: x, y, z and seconds to wait. */
    public List<double[]> stops() {
        return Route.read(path()).stream().map(point -> new double[]{point.x(), point.y(), point.z(), point.pause()}).toList();
    }

    /**
     * A copy with one more point, or without the last one, or with none.
     *
     * @param point x, y, z and seconds to wait; null takes points away
     */
    public Placement routed(double[] point, boolean all) {
        var points = new ArrayList<Object>(path());
        if (point != null) points.add(Route.write(new Route.Point(point[0], point[1], point[2], (int) point[3])));
        else if (all) points.clear();
        else if (!points.isEmpty()) points.remove(points.size() - 1);
        var next = new LinkedHashMap<>(extra);
        if (points.isEmpty()) next.remove("path");
        else next.put("path", points);
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, name, when, whenText, next);
    }

    /** The most points a patrol may have. */
    public static int maxPoints() { return Route.MAX_POINTS; }

    public Placement during(Schedule rule) {
        return new Placement(id, pack, packUuid, world, x, y, z, yaw, hidden, name, rule, rule.source(), extra);
    }
}
