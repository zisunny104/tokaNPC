package dev.toka.npc.place;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A patrol: from the placement through its points and back again, pausing where a point says. Points are joined by straight
 * lines; nothing here knows about blocks.
 */
final class Route {
    /** Blocks each tick: 1.5 a second, a stroll. */
    static final double SPEED = 0.075;
    static final int MAX_POINTS = 32;

    /** @param pause seconds to stand there */
    record Point(double x, double y, double z, int pause) {}

    private final List<Point> points;
    private int target = 1;
    private int waiting;
    private double x, y, z, yaw;

    /** @param points the placement first; at least two */
    Route(List<Point> points) {
        this.points = points;
        Point home = points.get(0);
        x = home.x();
        y = home.y();
        z = home.z();
    }

    /** The points as npcs.yml keeps them; rows that are not points are left out. */
    static List<Point> read(Object value) {
        var out = new ArrayList<Point>();
        if (value instanceof List<?> rows) for (Object row : rows)
            if (row instanceof Map<?, ?> map && map.get("x") instanceof Number px && map.get("y") instanceof Number py && map.get("z") instanceof Number pz)
                out.add(new Point(px.doubleValue(), py.doubleValue(), pz.doubleValue(), map.get("wait") instanceof Number wait ? Math.max(0, wait.intValue()) : 0));
        return out;
    }

    static Map<String, Object> write(Point point) {
        var row = new LinkedHashMap<String, Object>();
        row.put("x", point.x());
        row.put("y", point.y());
        row.put("z", point.z());
        row.put("wait", point.pause());
        return row;
    }

    /** A row of npcs.yml moved by as much; what is not a point stays as it is. */
    static Object shifted(Object row, double dx, double dy, double dz) {
        if (read(List.of(row)).isEmpty()) return row;
        var next = new LinkedHashMap<Object, Object>((Map<?, ?>) row);
        next.put("x", moved(next.get("x"), dx));
        next.put("y", moved(next.get("y"), dy));
        next.put("z", moved(next.get("z"), dz));
        return next;
    }

    private static double moved(Object value, double by) { return Math.round((((Number) value).doubleValue() + by) * 100) / 100.0; }

    /** Where the next step would lead, as x, y, z, yaw; null while standing at a point. Does not move. */
    double[] ahead() {
        if (waiting > 0) return null;
        Point to = points.get(target);
        double dx = to.x() - x, dy = to.y() - y, dz = to.z() - z, far = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double part = far <= SPEED ? 1 : SPEED / far;
        double facing = dx * dx + dz * dz < 1e-9 ? yaw : (Math.toDegrees(Math.atan2(-dx, dz)) + 360) % 360;
        return new double[]{x + dx * part, y + dy * part, z + dz * part, facing};
    }

    /** Counts down a pause, or takes the step that {@link #ahead} showed. */
    void advance() {
        if (waiting > 0) {
            waiting--;
            return;
        }
        double[] next = ahead();
        x = next[0];
        y = next[1];
        z = next[2];
        yaw = next[3];
        Point to = points.get(target);
        if (x == to.x() && y == to.y() && z == to.z() || Math.abs(x - to.x()) + Math.abs(y - to.y()) + Math.abs(z - to.z()) < 1e-6) {
            waiting = to.pause() * 20;
            target = (target + 1) % points.size();
        }
    }

    List<Point> points() { return points; }
}
