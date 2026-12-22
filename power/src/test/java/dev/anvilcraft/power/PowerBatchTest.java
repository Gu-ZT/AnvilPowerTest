package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerBatchTest {
    private static final Sphere ORIGIN = new Sphere(Vec3.ZERO, 1);
    private final PowerNetwork network = new PowerNetwork();
    private final List<GridState> events = new ArrayList<>();
    private final PowerNetworkListener listener = (port, before, after) -> this.events.add(after);

    @Test
    void powerOnlyBatchPreservesMembershipAndPublishesOncePerChangedGrid() {
        var producer = this.network.connect(ORIGIN, new Power(4, 0), this.listener);
        var consumer = this.network.connect(ORIGIN, new Power(0, 3), this.listener);
        var other = this.network.connect(ORIGIN.at(new Vec3(5, 0, 0)), Power.IDLE, this.listener);
        long id = producer.state().id();
        this.events.clear();
        this.network.batch(batch -> {
            producer.setPower(new Power(0, 0));
            consumer.setPower(new Power(0, 1));
            consumer.setPower(new Power(0, 7));
            other.setPower(new Power(1, 0));
            other.setPower(Power.IDLE);
        });
        assertEquals(new GridState(id, 2, 0, 7), consumer.state());
        assertEquals(List.of(producer.state(), consumer.state()), this.events);
        assertEquals(1, other.state().size());
    }

    @Test
    void anchoredAppendKeepsOriginalComponentAndPublishesOneFinalState() {
        var first = this.network.connect(ORIGIN, new Power(11, 0), this.listener);
        var original = first.grid();
        List<PowerPort> ports = new ArrayList<>(List.of(first));
        this.events.clear();
        this.network.batch(batch -> {
            for (int i = 1; i <= 128; i++) {
                ports.add(batch.connect(ORIGIN.at(new Vec3(i * 1.5, 0, 0)), new Power(0, 1), this.listener));
            }
            ports.getLast().setPower(new Power(10, 2));
            batch.connect(ORIGIN, new Power(25, 0), this.listener).close();
        });
        assertSame(original, ports.getLast().grid());
        assertEquals(new GridState(1, 129, 21, 129), first.state());
        assertEquals(129, this.events.size());
        assertTrue(this.events.stream().allMatch(first.state()::equals));
        SpatialUpdateTest.checkComponents(ports);
    }

    @Test
    void isolatedCycleAndSecondGridCannotBeMistakenForAppend() {
        List<PowerPort> ports = new ArrayList<>();
        ports.add(this.network.connect(ORIGIN, new Power(10, 0), this.listener));
        this.network.batch(batch -> {
            for (double x : new double[]{1.5, 6, 6.1, 6.2}) {
                ports.add(batch.connect(ORIGIN.at(new Vec3(x, 0, 0)), new Power(0, 2), this.listener));
            }
        });
        assertEquals(2, ports.getFirst().state().size());
        assertEquals(3, ports.getLast().state().size());
        SpatialUpdateTest.checkComponents(ports);
        this.network.batch(batch -> {
            for (double x : new double[]{3, 4.5}) {
                ports.add(batch.connect(ORIGIN.at(new Vec3(x, 0, 0)), new Power(0, 2), this.listener));
            }
        });
        assertEquals(new GridState(1, 7, 10, 12), ports.getLast().state());
        SpatialUpdateTest.checkComponents(ports);
    }

    @Test
    void creationMotionAndRemovalOnlyNotifyTheFinalState() {
        List<PowerPort> ports = new ArrayList<>();
        this.network.batch(batch -> {
            for (int i = 0; i < 100; i++) {
                ports.add(batch.connect(ORIGIN.at(new Vec3(i * 1.5, 0, 0)), Power.IDLE, this.listener));
            }
            ports.getFirst().setPower(new Power(8, 0));
            ports.getLast().setPower(new Power(0, 6));
            assertTrue(this.network.at(Vec3.ZERO).isEmpty());
            assertTrue(this.events.isEmpty());
        });
        assertEquals(100, this.events.size());
        assertTrue(this.events.stream().allMatch(state -> state.equals(new GridState(1, 100, 8, 6))));
        this.events.clear();
        var middle = ports.get(40);
        this.network.batch(batch -> {
            batch.moveTo(middle, Vec3.ZERO);
            middle.moveTo(new Vec3(60, 0, 0));
            batch.connect(ORIGIN, Power.IDLE, this.listener).close();
        });
        assertTrue(this.events.isEmpty());
        this.network.batch(batch -> {
            batch.disconnect(middle);
            middle.close();
            batch.setPower(ports.getLast(), new Power(0, 4));
        });
        ports.remove(middle);
        assertEquals(100, this.events.size());
        assertNotEquals(ports.getFirst().state().id(), ports.getLast().state().id());
        SpatialUpdateTest.checkComponents(ports);
        this.network.batch(batch -> ports.forEach(PowerPort::close));
        assertTrue(this.network.at(Vec3.ZERO).isEmpty());
    }

    @Test
    void partialRemovalReplacesTheGridIdAndNeverUsesTwoExpiringBridgesAsWitnesses() {
        List<PowerPort> ports = new ArrayList<>();
        this.network.batch(batch -> {
            for (int i = 0; i < 40; i++) {
                double x = i < 20 ? -1.75 : 1.75;
                ports.add(batch.connect(ORIGIN.at(new Vec3(x, 0, 0)), new Power(2, 1), this.listener));
            }
            ports.add(batch.connect(ORIGIN, Power.IDLE, this.listener));
            ports.add(batch.connect(ORIGIN, Power.IDLE, this.listener));
        });
        this.events.clear();
        this.network.batch(batch -> {
            ports.removeFirst().close();
            ports.removeFirst().close();
        });
        assertEquals(42, this.events.size());
        assertEquals(new GridState(3, 40, 76, 38), ports.getFirst().state());
        this.events.clear();
        this.network.batch(batch -> {
            ports.removeLast().close();
            ports.removeLast().close();
        });
        assertEquals(40, this.events.size());
        assertNotEquals(ports.getFirst().state().id(), ports.getLast().state().id());
        SpatialUpdateTest.checkComponents(ports);
    }

    @Test
    void removingEveryBridgeAtOnceRebuildsBothSidesAndPublishesFinalTotals() {
        final var left = this.network.connect(ORIGIN.at(new Vec3(-1.8, 0, 0)), new Power(20, 0), this.listener);
        final var right = this.network.connect(ORIGIN.at(new Vec3(1.8, 0, 0)), new Power(0, 7), this.listener);
        var bridges = new ArrayList<PowerPort>();
        for (int i = 0; i < 12; i++) {
            bridges.add(this.network.connect(ORIGIN, Power.IDLE, this.listener));
        }
        this.events.clear();
        this.network.batch(batch -> bridges.forEach(batch::disconnect));
        assertEquals(new GridState(left.id(), 1, 20, 0), left.state());
        assertEquals(new GridState(right.id(), 1, 0, 7), right.state());
        assertEquals(14, this.events.size());
        assertEquals(12, Collections.frequency(this.events, GridState.DISCONNECTED));
        assertTrue(bridges.stream().allMatch(port -> port.neighbors.isEmpty() && !port.reindex));
        right.moveTo(Vec3.ZERO);
        assertEquals(new GridState(left.id(), 2, 20, 7), right.state());
    }

    @Test
    void scatteredDiscardPreservesReverseSlotsWhenSurvivorsMoveAndDisconnect() {
        var ports = new ArrayList<PowerPort>();
        var random = new Random(65423);
        this.network.batch(batch -> {
            for (int i = 0; i < 256; i++) {
                var center = new Vec3(i % 16, 0, i / 16);
                ports.add(batch.connect(new Sphere(center, 4), new Power(i, 1), this.listener));
            }
        });
        for (int round = 0; round < 8; round++) {
            final var original = ports.getFirst().grid();
            Collections.shuffle(ports, random);
            var removed = new ArrayList<>(ports.subList(0, 20));
            ports.removeAll(removed);
            this.network.batch(batch -> removed.forEach(batch::disconnect));
            assertSame(original, ports.getFirst().grid());
            for (int i = 0; i < 8; i++) {
                ports.get(i).moveTo(new Vec3(random.nextDouble(15), 0, random.nextDouble(15)));
            }
            ports.removeLast().close();
            for (PowerPort a : ports) {
                var actual = new HashSet<>(a.neighbors);
                assertEquals(actual.size(), a.neighbors.size());
                for (PowerPort b : ports) {
                    assertEquals(a != b && a.range().intersects(b.range()), actual.contains(b));
                }
            }
            SpatialUpdateTest.checkComponents(ports);
        }
    }

    @Test
    void failuresDoNotLeavePartialChangesAndExpiredHandlesAreRejected() {
        final var other = new PowerNetwork().connect(ORIGIN, Power.IDLE, this.listener);
        final var port = this.network.connect(ORIGIN, Power.IDLE, this.listener);
        this.events.clear();
        var previous = new AtomicReference<PowerBatch>();
        var pending = new AtomicReference<PowerPort>();
        assertThrows(IllegalArgumentException.class, () -> this.network.batch(batch -> {
            previous.set(batch);
            pending.set(batch.connect(ORIGIN, Power.IDLE, this.listener));
            batch.moveTo(port, new Vec3(40, 0, 0));
            batch.disconnect(other);
        }));
        assertThrows(IllegalStateException.class, () -> previous.get().disconnect(port));
        assertThrows(IllegalStateException.class, () -> pending.get().setPower(Power.IDLE));
        assertThrows(IllegalStateException.class, () -> this.network.batch(batch -> {
            port.close();
            this.network.batch(nested -> {});
        }));
        assertThrows(IllegalStateException.class, () -> this.network.batch(batch -> {
            port.close();
            port.moveTo(Vec3.ZERO);
        }));
        assertEquals(Vec3.ZERO, port.position());
        assertEquals(1, port.state().size());
        assertTrue(this.events.isEmpty());
    }
}
