package dev.toka.npc.place;

import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import org.junit.Test;

import java.util.function.BiPredicate;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class WalkerTest {
    /** A cat in a world of full blocks; like every role it has noClip, for which the core reports no collisions. */
    private static Entity cat(BiPredicate<Integer, Integer> solidAtXY) {
        Level level = mock(Level.class);
        when(level.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(level.getBlock(anyInt(), anyInt(), anyInt(), anyBoolean())).thenAnswer(call -> {
            int x = call.getArgument(0), y = call.getArgument(1), z = call.getArgument(2);
            boolean solid = solidAtXY.test(x, y);
            Block block = mock(Block.class);
            when(block.canPassThrough()).thenReturn(!solid);
            var box = new SimpleAxisAlignedBB(x, y, z, x + 1, y + 1, z + 1);
            when(block.collidesWithBB(any(AxisAlignedBB.class))).thenAnswer(hit -> solid && box.intersectsWith(hit.getArgument(0)));
            return block;
        });
        Entity entity = mock(Entity.class);
        entity.noClip = true;
        when(entity.getLevel()).thenReturn(level);
        when(entity.getWidth()).thenReturn(0.6f);
        when(entity.getHeight()).thenReturn(0.7f);
        return entity;
    }

    @Test public void aRoleStandsOnTheFloor() {
        assertTrue(Walker.free(cat((x, y) -> y == 63), 0.5, 64, 0.5));
    }

    @Test public void aRoleDoesNotLeaveTheFloorOrWalkIntoBlocks() {
        assertFalse(Walker.free(cat((x, y) -> y == 63 && x < 0), 0.5, 64, 0.5));
        assertFalse(Walker.free(cat((x, y) -> y == 63 || x == 1), 0.8, 64, 0.5));
    }

    @Test public void aPatrolStopsAtAWall() {
        Entity entity = cat((x, y) -> y == 63 || x == 2 && y == 64);
        assertTrue(Walker.clear(entity, new Route.Point(0.5, 64, 0.5, 0), new Route.Point(1.5, 64, 0.5, 0)));
        assertFalse(Walker.clear(entity, new Route.Point(0.5, 64, 0.5, 0), new Route.Point(3.5, 64, 0.5, 0)));
    }
}
