package dev.toka.npc.place;

import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class RouteTest {
    @Test public void walksThereWaitsAndComesBack() {
        var route = new Route(List.of(new Route.Point(0, 64, 0, 0), new Route.Point(0, 64, 0.15, 1)));
        assertEquals(0.075, route.ahead()[2], 1e-9);
        route.advance();
        route.advance();
        assertNull(route.ahead());
        for (int tick = 0; tick < 20; tick++) route.advance();
        double[] back = route.ahead();
        assertTrue(back[2] < 0.15);
        assertEquals(180, back[3], 1e-9);
    }

    @Test public void aRouteMovesWithItsPlacement() {
        var one = PlacementStoreTest.one("baker-1").routed(new double[]{121.5, 64, -33.5, 3}, false);
        var moved = one.at("Chuklok", one.x() + 10.25, one.y() + 1, one.z(), 0);
        assertEquals(List.of(new Route.Point(131.75, 65, -33.5, 3)), Route.read(moved.path()));
        assertArrayEquals(new double[]{131.75, 65, -33.5, 3}, moved.stops().getFirst(), 0);
        assertEquals(one.path(), one.at(one.world(), one.x(), one.y(), one.z(), 45).path());
        assertTrue(one.at("other", 0, 64, 0, 0).path().isEmpty());
        assertFalse(one.at("other", 0, 64, 0, 0).extra().containsKey("path"));
        assertEquals("nonsense", Route.shifted("nonsense", 1, 1, 1));
    }

    @Test public void readsWhatItWrites() {
        var point = new Route.Point(1, 2, 3, 4);
        assertEquals(List.of(point), Route.read(List.of(Route.write(point), "nonsense", Map.of("x", 1))));
    }
}
