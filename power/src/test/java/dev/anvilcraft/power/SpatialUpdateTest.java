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

class SpatialUpdateTest {
    @Test
    void changingScaleAndShapeKeepsSymmetricExactAdjacencyAndComponentSums() {
        var random = new Random(32915);
        final var network = new PowerNetwork();
        List<PowerPort> ports = new ArrayList<>();
        for (int i = 0; i < 450; i++) {
            PowerRange range = shape(random);
            Power power = new Power(random.nextInt(8), random.nextInt(8));
            if (ports.size() < 40 || i % 4 == 0) {
                ports.add(network.connect(range, power, (port, before, after) -> {}));
            } else if (i % 4 == 1) {
                ports.remove(random.nextInt(ports.size())).close();
            } else {
                ports.get(random.nextInt(ports.size())).update(range, power);
            }
            Set<GridState> expected = new HashSet<>();
            for (PowerPort a : ports) {
                var adjacent = new HashSet<PowerPort>();
                for (PowerPort b : ports) {
                    if (a != b && a.range().intersects(b.range())) {
                        adjacent.add(b);
                    }
                }
                assertEquals(adjacent.size(), a.neighbors.size());
                assertEquals(adjacent, new HashSet<>(a.neighbors));
                if (a.range().contains(range.center())) {
                    expected.add(a.state());
                }
            }
            assertEquals(expected, network.at(range.center()));
            checkComponents(ports);
        }
    }

    private static PowerRange shape(Random random) {
        Vec3 center = new Vec3(random.nextInt(-80, 80), random.nextInt(-12, 12), random.nextInt(-80, 80));
        if (random.nextBoolean()) {
            return new Sphere(center, random.nextDouble(0.2, 32));
        }
        return new OrientedBox(center, new Vec3(random.nextDouble(0.2, 60), 1, 3),
            new Quaterniond().rotateXYZ(random.nextDouble(), random.nextDouble(), random.nextDouble()));
    }

    static void checkComponents(List<PowerPort> ports) {
        var remaining = new HashSet<>(ports);
        while (!remaining.isEmpty()) {
            var members = new ArrayList<PowerPort>();
            members.add(remaining.iterator().next());
            remaining.remove(members.getFirst());
            for (int i = 0; i < members.size(); i++) {
                for (var neighbor : members.get(i).neighbors) {
                    if (remaining.remove(neighbor)) {
                        members.add(neighbor);
                    }
                }
            }
            long min = members.stream().mapToLong(PowerPort::id).min().orElseThrow();
            long generation = members.stream().mapToLong(port -> port.power().generation()).sum();
            long demand = members.stream().mapToLong(port -> port.power().demand()).sum();
            GridState expected = new GridState(min, members.size(), generation, demand);
            for (PowerPort port : members) {
                assertEquals(expected, port.state());
            }
        }
    }

    @Test
    void displayFilterDoesNotHidePowerChangesFromDetailedListeners() {
        final var network = new PowerNetwork();
        List<GridState> displays = new ArrayList<>();
        List<GridState> detail = new ArrayList<>();
        var sphere = new Sphere(Vec3.ZERO, 32);
        final var listener = PowerNetworkListener.display((port, before, after) -> displays.add(after));
        var source = network.connect(sphere, Power.IDLE, listener);
        var other = network.connect(sphere, Power.IDLE, (port, before, after) -> detail.add(after));
        source.setPower(new Power(1, 0));
        source.setPower(new Power(2, 0));
        other.setPower(new Power(0, 3));
        assertEquals(3, displays.size());
        assertEquals(4, detail.size());
        assertEquals(other.state(), source.state());
    }
}
