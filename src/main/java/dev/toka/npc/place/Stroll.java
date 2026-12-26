package dev.toka.npc.place;

/**
 * Walking a few steps out in a straight line and back again, facing the way it did before.
 *
 * @param heading the yaw it sets off with
 * @param length  how far it goes before turning back
 */
record Stroll(double heading, double length) {
    private static final double[] LENGTHS = {1.5, 1, 0.5};
    private static final double[] TURNS = {0, 45, -45, 90, -90, 135, -135, 180};
    private static final int TICKS_A_BLOCK = 20;

    /**
     * The longest stroll with room, trying the directions from the first one outwards; null when there is none.
     *
     * @param first the yaw to try before the others
     */
    static Stroll choose(double x, double z, double first, Free free) {
        for (double length : LENGTHS)
            for (double turn : TURNS) {
                var stroll = new Stroll(first + turn, length);
                if (stroll.fits(x, z, free)) return stroll;
            }
        return null;
    }

    /** There and back. */
    int ticks() { return 2 * out(); }

    private int out() { return (int) Math.round(length * TICKS_A_BLOCK); }

    /** @return x, z and yaw after this many ticks, from a start at x, z */
    double[] at(double x, double z, int tick) {
        boolean back = tick > out();
        double gone = length * (back ? ticks() - tick : tick) / out(), facing = Math.toRadians(heading);
        double yaw = back ? heading + 180 : heading;
        return new double[]{x - Math.sin(facing) * gone, z + Math.cos(facing) * gone, (yaw % 360 + 360) % 360};
    }

    /** Every point on the way out must be free; the way back is the same. */
    private boolean fits(double x, double z, Free free) {
        for (int tick = 1; tick <= out(); tick++) {
            double[] at = at(x, z, tick);
            if (!free.at(at[0], at[1])) return false;
        }
        return true;
    }

    interface Free {
        boolean at(double x, double z);
    }
}
