package dev.toka.npc.place;

/** Walking a small circle that ends where it began, facing the way it did before. */
final class Spin {
    static final int TICKS = 60;
    static final double RADIUS = 0.6;

    private Spin() {}

    /**
     * @param side 1 turns one way, -1 the other
     * @return x, z and yaw after this many ticks, from a start at x, z facing yaw
     */
    static double[] at(double x, double z, double yaw, int side, int tick) {
        double turned = 2 * Math.PI * tick / TICKS, facing = Math.toRadians(yaw);
        double ahead = RADIUS * Math.sin(turned), aside = side * RADIUS * (1 - Math.cos(turned));
        return new double[]{x - Math.sin(facing) * ahead - Math.cos(facing) * aside,
                z + Math.cos(facing) * ahead - Math.sin(facing) * aside,
                ((yaw + side * 360.0 * tick / TICKS) % 360 + 360) % 360};
    }

    /** Whether a circle may be walked: every point of it must be free. */
    static boolean fits(double x, double z, double yaw, int side, Free free) {
        for (int tick = 1; tick <= TICKS; tick++) {
            double[] at = at(x, z, yaw, side, tick);
            if (!free.at(at[0], at[1])) return false;
        }
        return true;
    }

    interface Free {
        boolean at(double x, double z);
    }
}
