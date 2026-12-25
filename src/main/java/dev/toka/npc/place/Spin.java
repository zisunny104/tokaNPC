package dev.toka.npc.place;

/** Walking a small circle that ends where it began, facing the way it did before. */
final class Spin {
    static final int TICKS = 60;
    static final double RADIUS = 0.6;

    private Spin() {}

    /** @return x, z and yaw after this many ticks, from a start at x, z facing yaw */
    static double[] at(double x, double z, double yaw, int tick) {
        double turned = 2 * Math.PI * tick / TICKS, facing = Math.toRadians(yaw);
        double ahead = RADIUS * Math.sin(turned), aside = RADIUS * (1 - Math.cos(turned));
        return new double[]{x - Math.sin(facing) * ahead - Math.cos(facing) * aside,
                z + Math.cos(facing) * ahead - Math.sin(facing) * aside,
                (yaw + 360.0 * tick / TICKS) % 360};
    }
}
