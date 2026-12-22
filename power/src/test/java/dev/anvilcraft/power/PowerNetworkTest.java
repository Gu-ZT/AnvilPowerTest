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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerNetworkTest {
    private final PowerNetwork network = new PowerNetwork();
    private final List<GridState> events = new ArrayList<>();
    private final PowerNetwork.Listener record = (port, before, after) -> events.add(after);

    private PowerNetwork.Port connect(double x, Power power) {
        return network.connect(new Sphere(new Vec3(x, 0, 0), 1), power, record);
    }

    @Test
    void mobileBridgeMergesAndSplitsInTheSameCall() {
        var source = connect(-1.9, new Power(10, 0));
        var load = connect(1.9, new Power(0, 9));
        var bridge = connect(-17, Power.IDLE);
        long id = bridge.id();
        assertFalse(load.state().working());
        bridge.moveTo(new Vec3(-0.05, 0, 0));
        assertTrue(load.state().working());
        assertEquals(source.state(), load.state());
        assertEquals(3, load.state().size());
        events.clear();
        bridge.moveTo(new Vec3(0.05, 0, 0));
        assertTrue(events.isEmpty());
        bridge.moveTo(new Vec3(32.5, 0, 0));
        assertEquals(id, bridge.id());
        assertNotEquals(source.state().id(), load.state().id());
        assertFalse(load.state().working());
        assertTrue(network.at(Vec3.ZERO).isEmpty());
        assertEquals(Set.of(bridge.state()), network.at(bridge.position()));
        bridge.close();
        bridge.close();
        assertTrue(network.at(bridge.position()).isEmpty());
        assertEquals(GridState.DISCONNECTED, events.getLast());
        assertThrows(IllegalStateException.class, () -> bridge.moveTo(Vec3.ZERO));
    }

    @Test
    void samePositionDoesNotConflatePortsOrOverflowTotals() {
        Power generator = new Power(Integer.MAX_VALUE, 0);
        var one = connect(0, generator);
        var two = connect(0, generator);
        assertEquals(2L * Integer.MAX_VALUE, one.state().generation());
        assertNotEquals(one.id(), two.id());
        events.clear();
        one.setPower(generator);
        assertTrue(events.isEmpty());
        one.close();
        assertEquals(generator.generation(), two.state().generation());
        assertEquals(Set.of(two.state()), network.at(Vec3.ZERO));
    }

    @Test
    void rotationAndPowerArePublishedAtomically() {
        Vec3 size = new Vec3(4, 0.5, 0.5);
        var gen = network.connect(new OrientedBox(Vec3.ZERO, size, new Quaterniond()), new Power(1, 0), record);
        var lamp = connect(0, new Power(0, 6));
        lamp.moveTo(new Vec3(0, 0, 3));
        assertFalse(lamp.state().working());
        events.clear();
        gen.update(new OrientedBox(Vec3.ZERO, size, new Quaterniond().rotationY(Math.PI / 2)), new Power(6, 0));
        assertTrue(lamp.state().working());
        assertEquals(List.of(lamp.state(), lamp.state()), events);
        gen.setPower(new Power(5, 0));
        assertFalse(lamp.state().working());
        assertEquals(-1, lamp.state().balance());
        lamp.setPower(new Power(0, 5));
        assertTrue(lamp.state().working());
    }

    @Test
    void callbacksAreDeliveredAfterSettlementInFifoOrder() {
        var source = connect(0, new Power(2, 0));
        List<GridState> observed = new ArrayList<>();
        var load = network.connect(new Sphere(Vec3.ZERO, 1), new Power(0, 4), (port, before, after) -> {
            observed.add(after);
            assertEquals(after, source.state());
            if (!after.working()) {
                port.setPower(new Power(0, 2));
                assertEquals(1, observed.size());
            }
        });
        assertEquals(List.of(false, true), observed.stream().map(GridState::working).toList());
        assertTrue(load.state().working());
    }

    @Test
    void wideRangeAndAlternativePathSurviveRemoval() {
        var source = connect(-35, new Power(1, 0));
        var lamp = connect(35, new Power(0, 1));
        var wide = network.connect(new Sphere(Vec3.ZERO, 5000), Power.IDLE, record);
        var backup = network.connect(new Sphere(Vec3.ZERO, 36), Power.IDLE, record);
        assertEquals(lamp.state(), source.state());
        wide.close();
        assertTrue(lamp.state().working());
        backup.close();
        assertFalse(lamp.state().working());
        assertTrue(network.at(Vec3.ZERO).isEmpty());
    }

    @Test
    void randomizedMovingSpheresMatchAnExhaustiveConnectivityOracle() {
        Random random = new Random(7941);
        List<PowerNetwork.Port> ports = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            ports.add(connect(i * 3, new Power(i % 4, i % 5)));
        }
        for (int step = 0; step < 250; step++) {
            var moved = ports.get(random.nextInt(ports.size()));
            moved.moveTo(new Vec3(random.nextDouble(-18, 18), 0, 0));
            Set<PowerNetwork.Port> reachable = new HashSet<>(Set.of(moved));
            boolean expanded;
            do {
                expanded = false;
                for (var port : ports) {
                    if (reachable.stream().anyMatch(other -> other.position().distanceTo(port.position()) < 2)) {
                        expanded |= reachable.add(port);
                    }
                }
            } while (expanded);
            assertEquals(reachable.size(), moved.state().size());
            assertEquals(reachable.stream().mapToLong(p -> p.power().generation()).sum(), moved.state().generation());
            assertEquals(reachable.stream().mapToLong(p -> p.power().demand()).sum(), moved.state().demand());
            for (var port : ports) {
                assertEquals(reachable.contains(port), port.state().id() == moved.state().id());
            }
        }
    }
}
