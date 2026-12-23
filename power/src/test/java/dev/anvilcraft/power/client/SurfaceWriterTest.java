package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceWriterTest {
    @Test
    void batchesStaySeparateAndUseOriginRelativeCoordinates() {
        var origin = new Vec3(28_000_000, 40, -22_000_000);
        var center = origin.add(0.5, 0, -0.375);
        var grid = new GridRenderCache(73);
        var input = new ArrayList<PowerRange>();
        input.add(new Sphere(center, 2));
        input.add(new Sphere(center.add(1, 0, 0), 2));
        var first = grid.surfaces(input, true);
        input.clear();
        input.add(new OrientedBox(center, new Vec3(2, 3, 1), new Quaterniond().rotationY(Math.PI / 4)));
        var buffer = ByteBuffer.allocate(SurfaceWriter.bytes(3));
        var writer = new SurfaceWriter(buffer, origin, 3);
        writer.write(first);
        writer.write(grid.surfaces(input, false));
        assertEquals((float) (first.ranges().get(first.order().index(0)).center().x - origin.x), buffer.getFloat(4 * 16));
        assertEquals((float) (first.ranges().get(first.order().index(1)).center().x - origin.x), buffer.getFloat(11 * 16));
        assertEquals(-1 - PowerRangeRenderer.color(73), buffer.getFloat(5 * 16 + 12));
        assertEquals(1 + PowerRangeRenderer.color(73), buffer.getFloat(19 * 16 + 12));
        assertEquals(25, buffer.getFloat(9 * 16 + 12));
        assertEquals(31, buffer.getFloat(10 * 16 + 12));
        assertEquals(31, buffer.getFloat(25 * 16 + 12));
        assertEquals(-4, buffer.getFloat(27 * 16 + 12));
        assertEquals(-11, buffer.getFloat(29 * 16 + 12));
        assertEquals(-18, buffer.getFloat(31 * 16 + 12));
        assertEquals(31, buffer.getFloat(23 * 16 + 12));
        assertEquals(33, buffer.getFloat(24 * 16 + 12));
        assertEquals(Math.sqrt(0.5), buffer.getFloat(20 * 16), 1e-6);
    }

    @Test
    void tighteningNeverExcludesTheClosestPowerCellEvenAfterMotion() {
        var random = new Random(12);
        var ranges = new ArrayList<PowerRange>();
        for (int i = 0; i < 120; i++) {
            ranges.add(new Sphere(point(random), 3 + random.nextDouble() * 8));
        }
        var grid = new GridRenderCache(77);
        var bytes = ByteBuffer.allocate(SurfaceWriter.bytes(ranges.size()));
        for (int frame = 0; frame < 5; frame++) {
            ranges.set(frame, new Sphere(point(random), 8));
            var batch = grid.surfaces(ranges, false);
            new SurfaceWriter(bytes, Vec3.ZERO, ranges.size()).write(batch);
            for (int i = 0; i < 2000; i++) {
                var sample = point(random);
                double min = Double.POSITIVE_INFINITY;
                int owner = 0;
                for (int leaf = 0; leaf < ranges.size(); leaf++) {
                    Sphere s = (Sphere) ranges.get(batch.order().index(leaf));
                    double d = sample.distanceToSqr(s.center()) - s.radius() * s.radius();
                    if (d < min) {
                        min = d;
                        owner = leaf;
                    }
                }
                if (min <= 0) {
                    int offset = (9 + 7 * owner) * 16;
                    for (double value : new double[]{sample.x, sample.y, sample.z}) {
                        assertTrue(value >= bytes.getFloat(offset) - 1e-5 && value <= bytes.getFloat(offset + 16) + 1e-5);
                        offset += 4;
                    }
                }
            }
        }
    }

    @Test
    void radiusThreeSheetClipsInnerProxiesButLeavesTheOutsideUncut() {
        var ranges = new ArrayList<PowerRange>();
        for (int x = -2; x <= 2; x += 2) {
            for (int z = -2; z <= 2; z += 2) {
                ranges.add(new Sphere(new Vec3(x, 0, z), 3));
            }
        }
        var batch = new GridRenderCache(12).surfaces(ranges, false);
        var bytes = ByteBuffer.allocate(SurfaceWriter.bytes(ranges.size()));
        new SurfaceWriter(bytes, Vec3.ZERO, ranges.size()).write(batch);
        for (int leaf = 0; leaf < ranges.size(); leaf++) {
            var center = ranges.get(batch.order().index(leaf)).center();
            int low = (9 + SurfaceWriter.STRIDE * leaf) * 16;
            int high = low + 16;
            assertEquals(center.x == -2 ? -5 : center.x - 1, bytes.getFloat(low));
            assertEquals(center.x == 2 ? 5 : center.x + 1, bytes.getFloat(high));
            assertEquals(-3, bytes.getFloat(low + 4));
            assertEquals(3, bytes.getFloat(high + 4));
            assertEquals(center.z == -2 ? -5 : center.z - 1, bytes.getFloat(low + 8));
            assertEquals(center.z == 2 ? 5 : center.z + 1, bytes.getFloat(high + 8));
        }
    }

    @Test
    void onlyStrictlyContainedBoxesHaveEmptyProxies() {
        var box = new OrientedBox(Vec3.ZERO, new Vec3(1, 1, 3), new Quaterniond().rotationY(0.5));
        var grid = new GridRenderCache(90);
        for (double x : new double[]{0.25, 5}) {
            var batch = grid.surfaces(List.of(box, new Sphere(new Vec3(x, 0, 0), 6)), false);
            var buffer = ByteBuffer.allocate(SurfaceWriter.bytes(2));
            new SurfaceWriter(buffer, Vec3.ZERO, 2).write(batch);
            int start = batch.order().index(0) == 0 ? 4 : 11;
            assertEquals(x < 1, buffer.getFloat((start + 5) * 16) > buffer.getFloat((start + 6) * 16));
        }
    }

    @Test
    void mixedLeavesKeepDirectSpheresAndIndirectTieBreakers() {
        var center = Vec3.ZERO;
        var same = new Sphere(center, 3);
        var other = new Sphere(new Vec3(2, 0, 0), 3);
        var box = new OrientedBox(new Vec3(0, 1, 0), new Vec3(3, 1, 1), new Quaterniond().rotationY(0.7));
        var batch = new GridRenderCache(5).surfaces(List.of(same, box, same, other), false);
        var buffer = ByteBuffer.allocate(SurfaceWriter.bytes(4));
        var writer = new SurfaceWriter(buffer, Vec3.ZERO, 4);
        writer.write(batch);
        for (int leaf = 0; leaf < 4; leaf++) {
            int body = 4 + 7 * leaf;
            PowerRange shape = batch.ranges().get(batch.order().index(leaf));
            int first = pointer(buffer, body + 2);
            int split = pointer(buffer, body + 3);
            int end = pointer(buffer, body + 4);
            assertTrue(first > 0 && first <= split && split <= end);
            assertEquals(3, end - first);
            if (shape == same) {
                assertEquals(1, split - first);
                assertEquals(2, buffer.getFloat(16 * first));
            } else if (shape == box) {
                assertEquals(first, split);
            } else {
                assertEquals(1, end - split);
            }
            for (int i = split; i < end; i++) {
                int node = (int) buffer.getFloat(16 * i);
                assertTrue(node >= pointer(buffer, body + 5) && node < pointer(buffer, body + 6));
                int otherBody = -pointer(buffer, node);
                assertTrue(otherBody >= 4 && otherBody != body);
            }
        }
    }

    @Test
    void overflowNeverPublishesAPartialOrPreviousFrameList() {
        var grid = new GridRenderCache(9);
        for (int count : new int[]{40, 70}) {
            var ranges = new ArrayList<PowerRange>();
            var bytes = ByteBuffer.allocate(SurfaceWriter.bytes(count));
            for (int i = 0; i < count; i++) {
                ranges.add(new Sphere(Vec3.ZERO, 3));
                bytes.putFloat((6 + 7 * i) * 16 + 12, 127);
            }
            var writer = new SurfaceWriter(bytes, Vec3.ZERO, count);
            writer.write(grid.surfaces(ranges, false));
            assertTrue(writer.writtenBytes() <= bytes.limit());
            int fallbacks = 0;
            for (int leaf = 0; leaf < count; leaf++) {
                int start = 6 + 7 * leaf;
                if (pointer(bytes, start) == 0) {
                    fallbacks++;
                } else {
                    assertEquals(count - 1, pointer(bytes, start + 2) - pointer(bytes, start));
                }
            }
            assertTrue(fallbacks > 0);
            assertEquals(count > 65, fallbacks == count);
        }
    }

    private static int pointer(ByteBuffer bytes, int index) {
        return (int) bytes.getFloat(16 * index + 12);
    }

    private static Vec3 point(Random random) {
        return new Vec3(random.nextDouble() * 30, random.nextDouble() * 30, random.nextDouble() * 30);
    }
}
