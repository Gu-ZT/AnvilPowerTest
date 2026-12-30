package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

class PowerCoverageTest {
    private final PowerNetwork network = new PowerNetwork();
    private final List<PowerPort> events = new ArrayList<>();
    private final PowerNetworkListener display = PowerNetworkListener.display((port, before, after) -> this.events.add(port));

    private static PowerRanges ranges(double x, double wire, double supply) {
        Vec3 center = new Vec3(x, 0, 0);
        return new PowerRanges(OrientedBox.cube(center, 0.5), wire > 0 ? new Sphere(center, wire) : null,
            supply > 0 ? new Sphere(center, supply) : null);
    }

    private PowerPort lamp(double x) {
        return this.network.connect(ranges(x, 0, 0), new Power(0, 6), this.display);
    }

    @Test
    void bodyOverlapControlsMembershipAndDemandIndependently() {
        final var source = this.network.connect(ranges(0, 8, 3), new Power(8, 0), this.display);
        var lamp = this.lamp(8.5);
        Assertions.assertFalse(lamp.connected());
        lamp.moveTo(new Vec3(8.49, 0, 0));
        Assertions.assertTrue(lamp.connected());
        Assertions.assertSame(source.state(), lamp.state());
        Assertions.assertFalse(lamp.covered());
        Assertions.assertEquals(0, source.state().demand());
        lamp.moveTo(new Vec3(3.5, 0, 0));
        Assertions.assertFalse(lamp.covered());
        lamp.moveTo(new Vec3(3.49, 0, 0));
        Assertions.assertTrue(lamp.powered());
        Assertions.assertEquals(6, source.state().demand());
        Assertions.assertTrue(this.network.supplyAt(lamp.position()).isEmpty());
        Assertions.assertEquals(Set.of(source.state()), this.network.at(lamp.position()));
        Assertions.assertFalse(source.state().splitRanges());
        lamp.setPower(new Power(1, 10));
        Assertions.assertTrue(lamp.covered());
        Assertions.assertFalse(lamp.powered());
        Assertions.assertEquals(-1, source.state().balance());
        lamp.moveTo(new Vec3(4, 0, 0));
        Assertions.assertEquals(9, source.state().balance());
        Assertions.assertFalse(lamp.powered());
    }

    @Test
    void cornerOverlapPowersLoadWhoseCenterIsOutside() {
        this.network.connect(ranges(0, 6, 0), new Power(8, 0), this.display);
        final var station = this.network.connect(ranges(3, 0, 3), Power.IDLE, this.display);
        var lamp = this.lamp(0);
        lamp.moveTo(new Vec3(0, 0, 2));
        Assertions.assertTrue(this.network.supplyAt(lamp.position()).isEmpty());
        Assertions.assertTrue(lamp.powered());
        station.moveTo(new Vec3(4, 0, 0));
        Assertions.assertTrue(lamp.connected());
        Assertions.assertFalse(lamp.covered());
        Assertions.assertEquals(0, lamp.state().demand());
    }

    @Test
    void supplierMotionSwapsEqualLoadsAndPublishesBothWithoutChangingTotals() {
        final var source = this.network.connect(ranges(0, 9, 0), new Power(8, 0), this.display);
        var first = this.lamp(-5);
        var second = this.lamp(5);
        final var supplier = this.network.connect(ranges(-5, 0, 2), Power.IDLE, this.display);
        Assertions.assertTrue(first.powered());
        Assertions.assertFalse(second.covered());
        Assertions.assertTrue(source.state().splitRanges());
        final var before = source.state();
        this.events.clear();
        supplier.moveTo(second.position());
        Assertions.assertFalse(first.covered());
        Assertions.assertTrue(second.powered());
        Assertions.assertEquals(before, source.state());
        Assertions.assertEquals(2, this.events.size());
        Assertions.assertEquals(Set.of(first, second), Set.copyOf(this.events));
        final var extra = this.network.connect(ranges(5, 0, 3), Power.IDLE, this.display);
        Assertions.assertEquals(6, source.state().demand());
        supplier.close();
        Assertions.assertTrue(second.powered());
        extra.close();
        Assertions.assertFalse(second.covered());
        Assertions.assertEquals(0, source.state().demand());
        source.update(ranges(0, 9, 6), source.power());
        Assertions.assertFalse(source.state().splitRanges());
        Assertions.assertTrue(first.covered());
        Assertions.assertTrue(second.covered());
        Assertions.assertEquals(12, source.state().demand());
        Assertions.assertFalse(source.state().working());
    }

    @Test
    void onlyTransmissionBridgesAndCoverageFollowsGridSplits() {
        var left = this.network.connect(ranges(-3, 2, 8), new Power(8, 0), this.display);
        var right = this.network.connect(ranges(3, 2, 0), new Power(0, 3), this.display);
        var big = OrientedBox.cube(Vec3.ZERO, 2);
        var load = this.network.connect(new PowerRanges(big, null, null), new Power(0, 4), this.display);
        Assertions.assertNotEquals(left.state().id(), right.state().id());
        Assertions.assertSame(left.state(), load.state());
        Assertions.assertFalse(right.covered());
        Assertions.assertEquals(0, right.state().demand());
        var bridge = this.network.connect(ranges(0, 2, 0), Power.IDLE, this.display);
        Assertions.assertTrue(right.powered());
        Assertions.assertEquals(7, left.state().demand());
        bridge.update(ranges(0, 0, 2), Power.IDLE);
        Assertions.assertNotEquals(left.state().id(), right.state().id());
        Assertions.assertFalse(right.covered());
        Assertions.assertEquals(4, left.state().demand());
        this.network.batch(batch -> {
            batch.update(bridge, ranges(0, 2, 0), Power.IDLE);
            batch.setPower(load, new Power(0, 5));
        });
        Assertions.assertEquals(8, right.state().demand());
        Assertions.assertTrue(right.powered());
        left.close();
        Assertions.assertFalse(load.covered());
        Assertions.assertEquals(0, right.state().demand());
        Assertions.assertSame(load.state(), right.state());
    }

    @Test
    void independentSupplyReachesBeyondWiresAndKeepsItsOffsetWhenMoved() {
        var host = this.network.connect(ranges(0, 2, 0), new Power(8, 0), this.display);
        var field = new OrientedBox(new Vec3(6, 0, 0), new Vec3(3, 1, 1), new Quaterniond().rotationY(Math.PI / 2));
        final var device = this.network.connect(new PowerRanges(OrientedBox.cube(new Vec3(2.4, 0, 0), 0.5), null, field),
            Power.IDLE, this.display);
        var lamp = this.lamp(6);
        Assertions.assertTrue(lamp.powered());
        Assertions.assertTrue(this.network.at(lamp.position()).isEmpty());
        Assertions.assertEquals(Set.of(host.state()), this.network.supplyAt(lamp.position()));
        this.network.batch(batch -> {
            batch.moveTo(device, new Vec3(12.4, 0, 0));
            batch.moveTo(lamp, new Vec3(16, 0, 3.4));
        });
        Assertions.assertSame(device.state(), lamp.state());
        Assertions.assertEquals(8, host.state().balance());
        Assertions.assertTrue(lamp.covered());
        Assertions.assertFalse(lamp.powered());
        device.setPower(new Power(8, 1));
        Assertions.assertTrue(lamp.powered());
        Assertions.assertFalse(device.covered());
        Assertions.assertEquals(2, device.state().balance());
        device.close();
        Assertions.assertFalse(lamp.connected());
        Assertions.assertFalse(lamp.covered());
        Assertions.assertTrue(this.network.supplyAt(lamp.position()).isEmpty());
    }

    @Test
    void offsetSupplyChangesMembershipEvenWhenCoverageAndGridTotalsStayTheSame() {
        var lamp = this.lamp(0);
        var body = lamp.ranges().body();
        var supply = new Sphere(new Vec3(4, 0, 0), 1);
        final var before = lamp.state();
        this.events.clear();
        lamp.update(new PowerRanges(body, null, supply), lamp.power());
        Assertions.assertTrue(lamp.connected());
        Assertions.assertFalse(lamp.covered());
        Assertions.assertEquals(before, lamp.state());
        Assertions.assertEquals(List.of(lamp), this.events);
        this.events.clear();
        lamp.update(new PowerRanges(body, null, null), lamp.power());
        Assertions.assertFalse(lamp.connected());
        Assertions.assertEquals(List.of(lamp), this.events);
    }

    @Test
    void changingAnyCapabilityPreservesTheOtherContributions() {
        final var base = this.network.connect(ranges(0, 5, 0), new Power(5, 0), this.display);
        final var port = this.network.connect(ranges(2, 0, 0), Power.IDLE, this.display);
        final var other = this.lamp(3);
        for (int wire : List.of(0, 3)) {
            for (int supply : List.of(0, 2)) {
                for (int generation : List.of(0, 4)) {
                    for (int demand : List.of(0, 2)) {
                        port.update(ranges(2, wire, supply), new Power(generation, demand));
                        Assertions.assertSame(base.state(), port.state());
                        Assertions.assertEquals(5 + generation, other.state().generation());
                        Assertions.assertEquals(supply == 0 ? 0 : 6 + demand, base.state().demand());
                        Assertions.assertEquals(supply != 0, other.covered());
                        Assertions.assertEquals(supply != 0 && 5 + generation >= 6 + demand, port.powered());
                    }
                }
            }
        }
    }

    @Test
    void mixedBatchUpdatesMatchAnExhaustiveGeometryModel() {
        Random random = new Random(398673);
        List<PowerPort> ports = new ArrayList<>();
        for (int step = 0; step < 1800; step++) {
            if (step % 3 == 0) {
                this.network.batch(batch -> {
                    for (int i = 0; i < 5; i++) {
                        this.change(ports, random);
                    }
                });
            } else {
                this.change(ports, random);
            }
            this.checkSettlement(ports);
        }
    }

    private void change(List<PowerPort> ports, Random random) {
        double x = random.nextInt(-16, 17);
        Vec3 center = new Vec3(x, 0, 0);
        PowerRange wire = random.nextBoolean() ? new Sphere(center.add(random.nextInt(-4, 5), 0, 0), random.nextInt(1, 5)) : null;
        PowerRange supply = random.nextBoolean() ? new Sphere(center.add(random.nextInt(-4, 5), 0, 0), random.nextInt(1, 5)) : null;
        var next = new PowerRanges(OrientedBox.cube(center, 0.5), wire, supply);
        var power = new Power(random.nextInt(7), random.nextInt(7));
        if (ports.size() < 24 || random.nextInt(5) == 0) {
            ports.add(this.network.connect(next, power, this.display));
            return;
        }
        var port = ports.get(random.nextInt(ports.size()));
        switch (random.nextInt(4)) {
            case 0 -> port.moveTo(new Vec3(x, 0, 0));
            case 1 -> port.update(next, power);
            case 2 -> port.setPower(power);
            default -> {
                ports.remove(port);
                port.close();
            }
        }
    }

    private void checkSettlement(List<PowerPort> ports) {
        var expected = new HashMap<PowerPort, Long>();
        for (var port : ports) {
            if (port.ranges().transmission() == null || expected.containsKey(port)) {
                continue;
            }
            var wires = new ArrayList<>(List.of(port));
            var found = new HashSet<>(wires);
            for (int i = 0; i < wires.size(); i++) {
                for (var other : ports) {
                    if (other.ranges().transmission() != null && wires.get(i).range().intersects(other.range()) && found.add(other)) {
                        wires.add(other);
                    }
                }
            }
            for (var member : wires) {
                expected.put(member, port.id());
            }
        }
        for (var port : ports) {
            if (port.ranges().transmission() != null) {
                continue;
            }
            var anchor = ports.stream().filter(other -> other.ranges().transmission() != null
                && other.range().intersects(port.ranges().body())).findFirst();
            if (anchor.isEmpty() && port.ranges().supply() == null) {
                anchor = ports.stream().filter(other -> other.ranges().supply() != null
                    && other.ranges().supply().intersects(port.ranges().body())).findFirst();
            }
            if (anchor.isEmpty() || expected.containsKey(anchor.get())) {
                expected.put(port, anchor.map(expected::get).orElse(port.id()));
            }
        }
        for (var port : ports) {
            if (!expected.containsKey(port)) {
                final var supplier = ports.stream().filter(other -> other.ranges().supply() != null
                    && other.ranges().supply().intersects(port.ranges().body())).findFirst().orElseThrow();
                expected.put(port, expected.get(supplier));
            }
        }
        for (var port : ports) {
            long id = expected.get(port);
            var group = ports.stream().filter(item -> expected.get(item) == id).toList();
            Assertions.assertEquals(id, port.state().id(), "端口 " + port.id());
            Assertions.assertEquals(group.size(), port.state().size());
            Assertions.assertEquals(group.stream().anyMatch(item -> item.ranges().transmissionOnly()), port.state().splitRanges());
            Assertions.assertEquals(group.stream().anyMatch(item -> item.ranges().supply() != null
                && item.ranges().supply().intersects(port.ranges().body())), port.covered(), "覆盖状态 " + port.id());
            Assertions.assertEquals(group.stream().mapToLong(item -> item.power().generation()).sum(), port.state().generation());
            long demand = group.stream().filter(PowerPort::covered).mapToLong(item -> item.power().demand()).sum();
            Assertions.assertEquals(demand, port.state().demand());
        }
    }
}
