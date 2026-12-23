package dev.anvilcraft.power.extension;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerNetworkListener;
import dev.anvilcraft.power.RangeIntersections;
import dev.anvilcraft.power.Sphere;
import dev.anvilcraft.power.client.RangeMesh;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeExtensionTest {
    private final PowerNetwork network = new PowerNetwork();
    private final List<GridState> events = new ArrayList<>();
    private final PowerNetworkListener listener = (port, before, after) -> this.events.add(after);

    @Test
    void pairsAreSymmetricAndNeverUseBoundsAsFinalAnswer() {
        var relay = new SideRelay(Vec3.ZERO);
        var corner = new Sphere(new Vec3(1, 1.8, 1.8), 1);
        assertTrue(relay.bounds().intersects(corner.bounds()));
        assertFalse(relay.intersects(corner));
        assertFalse(corner.intersects(relay));
        var box = new OrientedBox(new Vec3(4, 0, 0), new Vec3(1, 1, 1), new Quaterniond().rotationY(0.4));
        assertTrue(box.intersects(relay));
        assertTrue(relay.intersects(box));
        assertFalse(relay.intersects(relay.at(new Vec3(4, 0, 0))));
        assertTrue(relay.intersects(relay.at(new Vec3(3.9, 0, 0))));
        assertThrows(IllegalArgumentException.class, () -> RangeIntersections.register(Sphere.class, SideRelay.class, (a, b) -> true));
        assertTrue(DelaunayTriangulator.triangulate(List.of(relay, corner)).isEmpty());
        assertEquals(1, DelaunayTriangulator.triangulate(List.of(relay, box)).size());
    }

    @Test
    void offsetAnchorMovesAcrossCellsAndBridgesLivePorts() {
        var source = this.network.connect(new Sphere(new Vec3(-1, 0, 0), 0.75), new Power(8, 0), this.listener);
        final var relay = this.network.connect(new SideRelay(new Vec3(-0.1, 0, 0)), Power.IDLE, this.listener);
        var right = new Vec3(3.3, 0, 0);
        assertEquals(Set.of(source.state()), this.network.at(right));
        var load = this.network.connect(OrientedBox.cube(new Vec3(4, 0, 0), 0.75), new Power(0, 6), this.listener);
        assertEquals(3, load.state().size());
        assertTrue(load.state().working());
        this.events.clear();
        relay.moveTo(new Vec3(-20, 0, 0));
        assertEquals(3, this.events.size());
        assertFalse(load.state().working());
        assertEquals(Set.of(load.state()), this.network.at(right));
        this.network.batch(batch -> batch.moveTo(relay, new Vec3(-0.1, 0, 0)));
        assertEquals(load.state(), source.state());
        assertTrue(load.state().working());
        assertEquals(6, this.events.size());
    }

    @Test
    void missingPairFailsBeforeNetworkMutationAndOnlyFinalBatchTypesMatter() {
        final var relay = this.network.connect(new SideRelay(Vec3.ZERO), Power.IDLE, this.listener);
        var sphere = new Sphere(Vec3.ZERO, 1);
        var port = this.network.connect(sphere, new Power(8, 0), this.listener);
        var beacon = new Beacon(sphere);
        final var before = port.state();
        this.events.clear();
        assertThrows(IllegalStateException.class, () -> this.network.connect(beacon, Power.IDLE, this.listener));
        assertThrows(IllegalStateException.class, () -> port.update(beacon, Power.IDLE));
        assertThrows(IllegalStateException.class, () -> this.network.batch(batch -> {
            batch.moveTo(relay, new Vec3(30, 0, 0));
            batch.update(port, beacon, Power.IDLE);
        }));
        assertSame(sphere, port.range());
        assertEquals(Set.of(before), this.network.at(Vec3.ZERO));
        assertEquals(Vec3.ZERO, relay.position());
        assertTrue(this.events.isEmpty());
        this.network.batch(batch -> {
            batch.update(port, beacon, Power.IDLE);
            batch.disconnect(relay);
        });
        assertEquals(Set.of(port.state()), this.network.at(Vec3.ZERO));
        assertEquals(1, port.state().size());
        assertThrows(IllegalStateException.class, () -> RangeMesh.of(beacon));
        port.close();
        this.network.connect(new SideRelay(Vec3.ZERO), Power.IDLE, this.listener);
    }
}
