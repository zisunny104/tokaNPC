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

    @Test public void readsWhatItWrites() {
        var point = new Route.Point(1, 2, 3, 4);
        assertEquals(List.of(point), Route.read(List.of(Route.write(point), "nonsense", Map.of("x", 1))));
    }
}
