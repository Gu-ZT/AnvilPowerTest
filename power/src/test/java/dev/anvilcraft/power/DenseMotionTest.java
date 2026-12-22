package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DenseMotionTest {
    private final PowerNetwork network = new PowerNetwork();
    private final List<PowerPort> ports = new ArrayList<>();
    private final List<GridState> events = new ArrayList<>();

    @Test
    void oldCellCanLoseTwoBridgesWhileAnotherGridJoinsInTheSameMove() {
        var center = this.connect(new Sphere(new Vec3(-0.25, 0, 0), 2));
        final var a = this.connect(new Sphere(new Vec3(-4.125, 0, 0), 2));
        final var b = this.connect(new Sphere(new Vec3(-4.125, 0.1, 0), 2));
        final var right = this.connect(OrientedBox.cube(new Vec3(3, 0, 0), 1));
        this.fill(40);
        this.events.clear();
        assertEquals(43, center.state().size());
        assertEquals(1, right.state().size());
        center.update(new Sphere(new Vec3(0.25, 0, 0), 2), new Power(7, 2));
        this.check();
        assertEquals(new GridState(a.id(), 2, 0, 0), b.state());
        assertEquals(new GridState(center.id(), 42, 7, 2), right.state());
        assertEquals(44, this.events.size());
        assertTrue(this.events.stream().allMatch(state -> state.equals(right.state()) || state.equals(a.state())));
        center.moveTo(Vec3.ZERO);
        this.check();
        assertEquals(1, right.state().size());
        center.moveTo(new Vec3(-0.25, 0, 0));
        assertEquals(43, a.state().size());
        this.check();
    }

    @Test
    void simultaneousChangesAtAndBeyondTheLimitKeepEveryEdgeAndItsReverseSlot() {
        var center = this.connect(new Sphere(Vec3.ZERO, 2));
        this.fill(40);
        for (int i = 0; i <= RangeIndex.MAX_CHANGES; i++) {
            this.connect(new Sphere(new Vec3(4, 0, 0), 2));
            this.events.clear();
            center.moveTo(new Vec3(0.125, 0, 0));
            assertEquals(42 + i, this.events.size());
            this.check();
            center.moveTo(Vec3.ZERO);
            assertEquals(41, center.state().size());
            this.check();
        }
        while (!this.ports.isEmpty()) {
            this.ports.removeLast().close();
            this.check();
        }
    }

    @Test
    void smallStepsInMixedDenseGridsPreserveExactEdgesWithoutPublishingUnchangedPower() {
        var random = new Random(91273);
        for (int i = 0; i < 160; i++) {
            var p = new Vec3(random.nextDouble(-5, 5), random.nextDouble(-2, 2), random.nextDouble(-5, 5));
            if (i % 7 == 0) {
                this.connect(new OrientedBox(p, new Vec3(1, 1.5, 1), new Quaterniond().rotationY(i)));
            } else {
                this.connect(new Sphere(p, 2.5 + random.nextDouble()));
            }
        }
        this.events.clear();
        for (int i = 0; i < 360; i++) {
            var port = this.ports.get(random.nextInt(this.ports.size()));
            port.moveTo(port.position().add(random.nextDouble(-0.45, 0.45), 0, random.nextDouble(-0.45, 0.45)));
            if (i % 7 == 0) {
                this.check();
            }
        }
        this.check();
        assertTrue(this.events.isEmpty());
    }

    private void fill(int size) {
        for (int i = 0; i < size; i++) {
            this.connect(new Sphere(Vec3.ZERO, 0.25));
        }
    }

    private PowerPort connect(PowerRange range) {
        var port = this.network.connect(range, Power.IDLE, (source, before, after) -> this.events.add(after));
        this.ports.add(port);
        return port;
    }

    private void check() {
        SpatialUpdateTest.checkComponents(this.ports);
        for (var port : this.ports) {
            Set<PowerPort> expected = new HashSet<>();
            for (var other : this.ports) {
                if (port != other && port.range().intersects(other.range())) {
                    expected.add(other);
                }
            }
            assertEquals(expected.size(), port.neighbors.size());
            assertEquals(expected, new HashSet<>(port.neighbors));
        }
    }
}
