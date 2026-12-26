package dev.toka.npc.place;

import org.junit.Test;

import static org.junit.Assert.*;

public class StrollTest {
    @Test public void goesOutAndComesBack() {
        var stroll = new Stroll(0, 1.5);
        assertArrayEquals(new double[]{10, 21.5, 0}, stroll.at(10, 20, stroll.ticks() / 2), 1e-9);
        assertArrayEquals(new double[]{10, 20, 180}, stroll.at(10, 20, stroll.ticks()), 1e-9);
    }

    /** Facing south into a wall it sets off elsewhere; in a narrow spot it goes less far. */
    @Test public void findsRoom() {
        var walled = Stroll.choose(0, 0, 0, (x, z) -> z <= 0.01);
        assertEquals(90, walled.heading(), 1e-9);
        assertEquals(1.5, walled.length(), 1e-9);
        assertEquals(0.5, Stroll.choose(0, 0, 0, (x, z) -> Math.hypot(x, z) <= 0.7).length(), 1e-9);
        assertNull(Stroll.choose(0, 0, 0, (x, z) -> false));
    }
}
