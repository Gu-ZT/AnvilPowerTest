package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceCandidatesTest {
    private final SurfaceCandidates candidates = new SurfaceCandidates(256);
    private final GridRenderCache grid = new GridRenderCache(17);

    @Test
    void bothSidesOfTheGuardCanMoveIntoRangeWithoutChangingTheTree() {
        for (int axis = 0; axis < 3; axis++) {
            var direction = new Vec3(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            for (double shift : new double[]{0, 0.5, 1, 0, 1.25, 2.75, 0}) {
                var a = new Sphere(direction.scale(shift), 1);
                var b = new Sphere(direction.scale(5.5 - shift), 1);
                var batch = this.grid.surfaces(List.of(a, b), false);
                this.compare(batch, Vec3.ZERO, 0);
                this.compare(batch, Vec3.ZERO, 0);
                if (shift == 0) {
                    // 两体间距尚大于局部表的 1.5，扩张后的两个查询端恰好能命中。
                    assertEquals(1, this.candidates.length(0));
                }
            }
        }
    }

    @Test
    void changingGridOffsetsAndCameraNeverReusesOldBufferAddresses() {
        var center = new Vec3(28_000_000, -128, -23_000_000);
        var ranges = new ArrayList<PowerRange>();
        for (int i = 0; i < 200; i++) {
            ranges.add(new Sphere(center.add(i % 20 * 7, 0, i / 20 * 7), 21));
        }
        var saved = this.grid.surfaces(ranges, false);
        for (int frame = 0; frame < 25; frame++) {
            ranges.set(0, new Sphere(center.add(frame * 0.125, 0, 0), 21));
            this.compare(this.grid.surfaces(ranges, frame % 2 == 0), center.add(0, frame * 0.125, 0), frame % 5);
        }
        this.compare(saved, Vec3.ZERO, 7);
        this.compare(saved, center, 0);
    }

    @Test
    void mixedFramesWithChangedMembershipMatchUncachedTraversalByteForByte() {
        var random = new Random(7743);
        var ranges = new ArrayList<PowerRange>();
        for (int i = 0; i < 180; i++) {
            ranges.add(new Sphere(new Vec3(i % 15 * 5, 0, i / 15 * 5), 3));
        }
        for (int frame = 0; frame < 95; frame++) {
            int i = random.nextInt(ranges.size());
            Vec3 p = ranges.get(i).center();
            switch (frame % 6) {
                case 0 -> ranges.set(i, new OrientedBox(p, new Vec3(1, 3, 4), new Quaterniond().rotationY(frame)));
                case 1 -> ranges.set(i, new Sphere(p, 0.5 + random.nextDouble() * 16));
                case 2 -> ranges.set(i, ranges.getFirst());
                case 3 -> Collections.swap(ranges, i, 8);
                case 4 -> ranges.removeLast();
                default -> ranges.add(new Sphere(p.add(2, 3, 4), 7));
            }
            var batch = this.grid.surfaces(ranges, false);
            this.compare(batch, new Vec3(frame / 3.0, 17, 9), frame % 4);
            this.compare(batch, new Vec3(frame / 3.0, 17, 9), 0);
            this.compare(batch, new Vec3(frame / 3.0, 17.25, 9), 2);
        }
    }

    @Test
    void oversizedOrIncompleteListsUseTheTreeAndKeepTheSameGpuBudget() {
        var pair = new Sphere(Vec3.ZERO, 3);
        for (int count : new int[]{48, 160}) {
            var batch = this.grid.surfaces(Collections.nCopies(count, pair), true);
            this.compare(batch, Vec3.ZERO, 0);
            this.compare(batch, Vec3.ZERO, 3);
            assertTrue(this.candidates.length(count - 1) < 0);
        }
    }

    private void compare(SurfaceBatch batch, Vec3 camera, int prefix) {
        int size = prefix + batch.ranges().size();
        var actual = ByteBuffer.allocateDirect(SurfaceWriter.bytes(size)).order(ByteOrder.nativeOrder());
        var expected = ByteBuffer.allocate(actual.capacity()).order(ByteOrder.nativeOrder());
        var cached = new SurfaceWriter(actual, camera, size);
        var baseline = new SurfaceWriter(expected, camera, size);
        if (prefix != 0) {
            var other = new GridRenderCache(70).surfaces(Collections.nCopies(prefix, new Sphere(camera, 2)), false);
            cached.write(other);
            baseline.write(other);
        }
        cached.write(batch, this.candidates);
        baseline.write(batch);
        assertEquals(baseline.writtenBytes(), cached.writtenBytes());
        assertEquals(-1, expected.limit(baseline.writtenBytes()).mismatch(actual.limit(cached.writtenBytes())));
    }
}
