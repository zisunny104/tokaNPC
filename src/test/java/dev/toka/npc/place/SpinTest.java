package dev.toka.npc.place;

import org.junit.Test;

import static org.junit.Assert.*;

public class SpinTest {
    @Test public void endsWhereItBegan() {
        for (int side : new int[]{1, -1}) assertArrayEquals(new double[]{10, 20, 90}, Spin.at(10, 20, 90, side, Spin.TICKS), 1e-9);
    }

    @Test public void startsForwardAndStaysClose() {
        assertTrue(Spin.at(0, 0, 0, 1, 1)[1] > 0);
        for (int tick = 0; tick <= Spin.TICKS; tick++) {
            double[] at = Spin.at(0, 0, 0, 1, tick);
            assertTrue(Math.hypot(at[0], at[1]) <= 2 * Spin.RADIUS + 1e-9);
        }
    }

    /** Facing south with a wall on the west: only the circle to the east fits. */
    @Test public void aWallLeavesOnlyTheOtherSide() {
        Spin.Free eastOnly = (x, z) -> x >= -0.01;
        assertFalse(Spin.fits(0, 0, 0, 1, eastOnly));
        assertTrue(Spin.fits(0, 0, 0, -1, eastOnly));
    }
}
