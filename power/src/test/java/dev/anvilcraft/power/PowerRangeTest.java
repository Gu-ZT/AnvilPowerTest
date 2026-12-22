package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerRangeTest {
    @Test
    void rotationChangesTheContactAndCannotBeMutatedFromOutside() {
        Quaternionf turn = new Quaternionf().rotateY((float) Math.PI / 2).mul(3);
        OrientedBox beam = new OrientedBox(new Vec3(30_000_000, 20, 0.25), new Vec3(4, 1, 0.5), turn);
        turn.identity();
        beam.rotation().identity();
        assertTrue(beam.contains(beam.center().add(0, 0, 3)));
        assertFalse(beam.contains(beam.center().add(3, 0, 0)));
        assertTrue(beam.bounds().getZsize() > beam.bounds().getXsize());
        OrientedBox moved = beam.at(Vec3.ZERO);
        assertTrue(moved.intersects(OrientedBox.cube(new Vec3(0, 0, 3), 0.5)));
        assertFalse(moved.intersects(OrientedBox.cube(new Vec3(3, 0, 0), 0.5)));
    }

    @Test
    void broadPhaseCornersAreNotElectricalContacts() {
        OrientedBox beam = new OrientedBox(Vec3.ZERO, new Vec3(4, 0.25, 0.25), new Quaterniond().rotateZ(Math.PI / 4));
        OrientedBox parallel = beam.at(new Vec3(0, 1, 0));
        Sphere sphere = new Sphere(new Vec3(2, -2, 0), 0.5);
        assertTrue(beam.bounds().intersects(parallel.bounds()));
        assertTrue(beam.bounds().intersects(sphere.bounds()));
        assertFalse(beam.intersects(parallel));
        assertFalse(beam.intersects(sphere));
        assertFalse(sphere.intersects(beam));
        Sphere touchingBeam = sphere.at(new Vec3(2, 2.5, 0));
        assertTrue(touchingBeam.intersects(beam));
        assertTrue(beam.intersects(touchingBeam));
    }

    @Test
    void contactRequiresVolumeEvenAtEdgesAndCorners() {
        OrientedBox cube = OrientedBox.cube(Vec3.ZERO, 0.5);
        Sphere ball = new Sphere(new Vec3(0.9, 0.9, 0), 0.5);
        assertFalse(cube.intersects(cube.at(new Vec3(1, 0, 0))));
        assertFalse(cube.intersects(ball));
        assertTrue(cube.intersects(ball.at(new Vec3(0.8, 0.8, 0))));
        assertFalse(ball.intersects(ball.at(ball.center().add(0, 0, 1))));
        assertTrue(ball.intersects(ball.at(ball.center().add(0, 0, 0.999))));
        assertTrue(cube.contains(new Vec3(0.5, 0, 0)));
    }

    @Test
    void arbitraryTiltIsSymmetricForSkewBoxes() {
        Vec3 size = new Vec3(2.5, 0.12, 0.12);
        OrientedBox a = new OrientedBox(Vec3.ZERO, size, new Quaterniond().rotateY(Math.PI / 4));
        OrientedBox b = new OrientedBox(new Vec3(0.5, 0, 0.5), size, new Quaterniond().rotateZ(Math.PI / 3));
        assertTrue(a.bounds().intersects(b.bounds()));
        assertFalse(a.intersects(b));
        assertEquals(a.intersects(b), b.intersects(a));
        assertTrue(a.intersects(b.at(Vec3.ZERO)));
    }

    @Test
    void quarterTurnDoesNotConnectAFlushNeighbor() {
        var beam = new OrientedBox(Vec3.ZERO, new Vec3(4.5, 1.5, 1.5), new Quaterniond().rotationY(Math.PI / 2));
        var lamp = OrientedBox.cube(new Vec3(2, 0, -3), 0.5);
        var sphere = new Sphere(lamp.center(), 0.5);
        assertFalse(beam.intersects(lamp));
        assertFalse(beam.intersects(sphere));
        assertTrue(beam.contains(new Vec3(1.5, 0, 3)));
        assertTrue(beam.intersects(lamp.at(new Vec3(1.99999, 0, -3))));
    }

    @Test
    void invalidInputFailsBeforeIndexing() {
        assertThrows(IllegalArgumentException.class, () -> new Sphere(Vec3.ZERO, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Sphere(new Vec3(Double.POSITIVE_INFINITY, 0, 0), 1));
        assertThrows(IllegalArgumentException.class, () -> OrientedBox.cube(Vec3.ZERO, -1));
        assertThrows(IllegalArgumentException.class, () -> new OrientedBox(Vec3.ZERO, new Vec3(1, 1, 1), new Quaterniond(0, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> new Power(-1, 0));
    }
}
