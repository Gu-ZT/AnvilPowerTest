package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BulkIndexTest {
    private final PowerNetwork network = new PowerNetwork();
    private final List<PowerPort> ports = new ArrayList<>();
    private final List<Long> changes = new ArrayList<>();
    private final PowerNetworkListener listen = (port, before, after) -> this.changes.add(port.id());

    @Test
    void prefixProofPublishesOnceAndReverseSlotsSurviveEditsAndRebuilding() {
        this.network.batch(batch -> {
            for (int i = 0; i < 240; i++) {
                var range = new Sphere(new Vec3(i % 20 - 10, 0, i / 20 - 6), 2.2 + i % 7 * 0.3);
                this.ports.add(batch.connect(range, new Power(i % 8, i % 3), this.listen));
            }
            batch.connect(new Sphere(Vec3.ZERO, 8), Power.IDLE, this.listen).close();
        });
        assertEquals(this.ports.stream().map(PowerPort::id).toList(), this.changes);
        this.check();
        var random = new Random(712);
        Collections.shuffle(this.ports, random);
        for (int i = 0; i < 40; i++) {
            this.ports.removeLast().close();
            this.ports.get(i).moveTo(new Vec3(random.nextDouble(-15, 15), 0, 0));
        }
        this.check();
        this.network.batch(batch -> {
            for (int i = 0; i < this.ports.size(); i++) {
                batch.moveTo(this.ports.get(i), new Vec3(i % 2 * 100, 1, i % 10));
            }
        });
        this.check();
        assertEquals(100, this.ports.getFirst().state().size());
        this.ports.forEach(PowerPort::close);
        assertTrue(this.network.at(Vec3.ZERO).isEmpty());
    }

    @Test
    void disconnectedPrefixesCanStillMergeAndTangencyCannotBridgeSaturatedCells() {
        this.network.batch(batch -> {
            for (double x : new double[]{0, 6, 3, 10, 1e12, -1e12, 1e12 + 4, -1e12 - 4}) {
                for (int i = 0; i < 10; i++) {
                    this.ports.add(batch.connect(new Sphere(new Vec3(x, 0, 0), 2), Power.IDLE, this.listen));
                }
            }
        });
        this.check();
        assertEquals(30, this.ports.getFirst().state().size());
        assertEquals(10, this.ports.getLast().state().size());
        this.ports.getLast().moveTo(new Vec3(-1e12 - 3, 0, 0));
        this.check();
        assertEquals(20, this.ports.getLast().state().size());
    }

    @Test
    void mixedShapesAndNonemptyIndexKeepExistingNeighbors() {
        var anchor = this.network.connect(OrientedBox.cube(Vec3.ZERO, 2), Power.IDLE, this.listen);
        this.ports.add(anchor);
        this.network.batch(batch -> {
            for (int i = 0; i < 100; i++) {
                this.ports.add(batch.connect(new Sphere(new Vec3(i, 0, 0), 2), Power.IDLE, this.listen));
            }
        });
        this.check();
        assertEquals(101, anchor.state().size());
        this.network.batch(batch -> this.ports.forEach(port -> batch.moveTo(port, port.position().add(0, 9, 0))));
        this.check();
    }

    @Test
    void mixedScaleBuildAndSparseBoxLayerMatchAllPairsAcrossCellBoundaries() {
        final var random = new Random(65444);
        this.network.batch(batch -> {
            for (int i = 0; i < 160; i++) {
                Vec3 center = new Vec3(i * 16 - 1232, 0, 3);
                this.ports.add(batch.connect(OrientedBox.cube(center, 0.5), Power.IDLE, this.listen));
                if (i % 4 == 0) {
                    var sphere = new Sphere(center.add(0, random.nextDouble(-4, 4), 0), 48);
                    this.ports.add(batch.connect(sphere, new Power(2, 1), this.listen));
                }
            }
            this.ports.add(batch.connect(new Sphere(Vec3.ZERO, 4000), Power.IDLE, this.listen));
        });
        this.check();
        assertEquals(201, this.ports.getFirst().state().size());
        this.ports.removeLast().close();
        for (int i = 0; i < 25; i++) {
            this.ports.get(i * 5 + 1).moveTo(new Vec3(10000, i * 80, 0));
        }
        this.check();
    }

    private void check() {
        SpatialUpdateTest.checkComponents(this.ports);
        for (PowerPort a : this.ports) {
            assertFalse(a.reindex);
            Set<PowerPort> expected = new HashSet<>();
            for (PowerPort b : this.ports) {
                if (a != b && a.range().intersects(b.range())) {
                    expected.add(b);
                }
            }
            assertEquals(expected.size(), a.neighbors.size());
            assertEquals(expected, new HashSet<>(a.neighbors));
            assertTrue(this.network.at(a.position()).contains(a.state()));
        }
    }
}
