package dev.anvilcraft.powertest.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpaqueLayerTest {
    private static final Vector3f DOWN = new Vector3f(0, -1, 0);
    private static final Vec3 EYE = new Vec3(0.5, 273.62, 0.5);
    private static final AABB CENTER = new AABB(-31.5, -31.5, -31.5, 32.5, 32.5, 32.5);

    @Test
    void onlyEntireProjectedFootprintsBehindTheWallAreHidden() {
        var layer = new OpaqueLayer();
        layer.prepare(EYE, DOWN, p -> p.getY() == 264);
        assertTrue(layer.hides(CENTER));
        assertFalse(layer.hides(CENTER.move(0, 240, 0)));
        assertFalse(layer.hides(CENTER.move(0, 310, 0)));
        assertFalse(layer.hides(CENTER.move(440, 0, 0)));
        // This one-cell slit is neither the center nor a corner of the projected box.
        layer.prepare(EYE, DOWN, p -> p.getY() == 264 && !(p.getX() == 1 && p.getZ() == 0));
        assertFalse(layer.hides(CENTER));
        assertTrue(layer.hides(CENTER.move(-168, 0, 0)));
        layer.prepare(EYE, DOWN, p -> false);
        assertFalse(layer.hides(CENTER.move(-168, 0, 0)));
    }

    @Test
    void movingCameraAndRemovingOrReplacingBlocksTakeEffectOnTheNextFrame() {
        var layer = new OpaqueLayer();
        Predicate<BlockPos> opening = p -> p.getY() == 264 && p.getX() != 1;
        var small = new AABB(0, 0, 0, 1, 1, 1);
        layer.prepare(new Vec3(0.8, 273, 0.5), DOWN, opening);
        assertTrue(layer.hides(small));
        layer.prepare(new Vec3(1.1, 273, 0.5), DOWN, opening);
        assertFalse(layer.hides(small));
        layer.prepare(new Vec3(1.1, 273, 0.5), DOWN, p -> p.getY() == 264);
        assertTrue(layer.hides(small));
        layer.prepare(new Vec3(1.1, 273, 0.5), DOWN, p -> false);
        assertFalse(layer.hides(small));
    }

    @Test
    void allSixDirectionsAndNegativeWorldCoordinatesUseTheSameProjection() {
        var layer = new OpaqueLayer();
        var eye = new Vec3(-99.5, -84.5, -71.5);
        for (int sign : new int[]{-1, 1}) {
            for (int axis = 0; axis < 3; axis++) {
                var forward = new Vector3f().setComponent(axis, sign);
                var offset = new Vec3(forward).scale(75);
                var center = eye.add(offset);
                var wall = BlockPos.containing(eye.add(new Vec3(forward).scale(5)));
                layer.prepare(eye, forward, p -> (forward.x != 0 && p.getX() == wall.getX())
                    || (forward.y != 0 && p.getY() == wall.getY()) || (forward.z != 0 && p.getZ() == wall.getZ()));
                assertTrue(layer.hides(new AABB(center.add(-3), center.add(3))));
                assertFalse(layer.hides(new AABB(eye.add(-1), eye.add(1))));
            }
        }
    }

    @Test
    void emptySpaceNeedsOnlyBoundedProbesAndNoPerRangeWorldReads() {
        var layer = new OpaqueLayer();
        var reads = new AtomicInteger();
        layer.prepare(EYE, DOWN, p -> {
            reads.incrementAndGet();
            return false;
        });
        for (int i = 0; i < 2048; i++) {
            assertFalse(layer.hides(CENTER));
        }
        assertEquals(55, reads.get());
    }
}
