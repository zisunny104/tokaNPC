package dev.toka.npc.place;

import org.junit.Test;

import static org.junit.Assert.*;

public class SpinTest {
    @Test public void endsWhereItBegan() {
        double[] end = Spin.at(10, 20, 90, Spin.TICKS);
        assertArrayEquals(new double[]{10, 20, 90}, end, 1e-9);
    }

    @Test public void startsForwardAndStaysClose() {
        double[] first = Spin.at(0, 0, 0, 1);
        assertTrue(first[1] > 0);
        for (int tick = 0; tick <= Spin.TICKS; tick++) {
            double[] at = Spin.at(0, 0, 0, tick);
            assertTrue(Math.hypot(at[0], at[1]) <= 2 * Spin.RADIUS + 1e-9);
        }
    }
}
