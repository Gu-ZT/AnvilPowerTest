package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceOrderTest {
    @Test
    void reusesHintsForSmallMotionButRefitsBeforeDronesCrossTheOldNeighborhood() {
        var grid = new GridRenderCache(1);
        var fixed = new Sphere(Vec3.ZERO, 2.5);
        var before = grid.surfaces(List.of(fixed, new Sphere(new Vec3(4, 0, 0), 2.5)), false);
        var drift = grid.surfaces(List.of(fixed, new Sphere(new Vec3(3.5, 0, 0), 2.5)), false);
        assertSame(before.order(), drift.order());
        var close = grid.surfaces(List.of(fixed, new Sphere(new Vec3(1, 0, 0), 2.5)), false);
        assertEquals(1, close.order().neighbors(0).length);
        assertEquals(0, before.order().neighbors(0).length);
        assertFalse(close.order().matches(List.of(fixed, new Sphere(new Vec3(1, 0, 0), 8))));
        assertFalse(close.order().matches(List.of(fixed, OrientedBox.cube(new Vec3(1, 0, 0), 1))));
    }

    @Test
    void packedRowRetainsBothEndsAndTheAdjacentRowForTightening() {
        var ranges = new ArrayList<PowerRange>();
        for (int i = -32; i <= 32; i++) {
            ranges.add(new Sphere(new Vec3(i / 32.0, 0, 0), 2.5));
        }
        ranges.add(new Sphere(new Vec3(0, 0, 2), 2.5));
        var batch = new GridRenderCache(2).surfaces(ranges, false);
        var data = ByteBuffer.allocate(SurfaceWriter.bytes(ranges.size()));
        new SurfaceWriter(data, Vec3.ZERO, ranges.size()).write(batch);
        for (int leaf = 0; leaf < ranges.size(); leaf++) {
            int local = batch.order().index(leaf);
            if (local == 65) {
                continue;
            }
            double x = ranges.get(local).center().x;
            int low = (9 + SurfaceWriter.STRIDE * leaf) * 16;
            assertEquals(local == 0 ? x - 2.5 : x - 1.0 / 64, data.getFloat(low));
            assertEquals(local == 64 ? x + 2.5 : x + 1.0 / 64, data.getFloat(low + 16));
            if (local == 32) {
                assertEquals(1, data.getFloat(low + 24));
            }
        }
    }

    @Test
    void saturatedTreeStartsOnTheQuerySideAndKeepsABoundedList() {
        var ranges = new ArrayList<PowerRange>();
        for (int i = 0; i < 256; i++) {
            ranges.add(new Sphere(new Vec3(i / 256.0, 0, 0), 2.5));
        }
        var tree = new SurfaceOrder(ranges);
        int[] last = tree.neighbors(255);
        assertTrue(last.length <= 96);
        assertTrue(Arrays.stream(last).anyMatch(index -> index == 254));
        assertTrue(Arrays.stream(last).noneMatch(index -> index == 255));
    }
}
