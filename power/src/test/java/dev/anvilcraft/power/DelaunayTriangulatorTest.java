package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static dev.anvilcraft.power.DelaunayTriangulator.triangulate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DelaunayTriangulatorTest {
    @Test
    void allAxisGridsUseTheLowToHighDiagonalRegardlessOfInsertionOrder() {
        this.checkGrid(5, 1, 4);
        this.checkGrid(4, 5, 1);
        this.checkGrid(1, 5, 4);
        this.checkGrid(4, 3, 3);
    }

    private void checkGrid(int nx, int ny, int nz) {
        var origin = new Vec3(28_000_000.125, -34.5, -22_000_000.25);
        var relays = new ArrayList<Sphere>();
        for (int x = 0; x < nx; x++) {
            for (int y = 0; y < ny; y++) {
                for (int z = 0; z < nz; z++) {
                    relays.add(new Sphere(origin.add(2 * x, 1.5 * y, 3 * z), 3));
                }
            }
        }
        // 每个格只允许沿正轴、正向面对角或正向体对角走一步。
        var expected = new HashSet<LineSegment>();
        for (var a : relays) {
            for (var b : relays) {
                Vec3 d = b.center().subtract(a.center());
                if (a != b && d.x >= 0 && d.x <= 2 && d.y >= 0 && d.y <= 1.5 && d.z >= 0 && d.z <= 3) {
                    expected.add(new LineSegment(a.center(), b.center()));
                }
            }
        }
        var result = triangulate(relays);
        assertEquals(expected.size(), result.size());
        assertEquals(expected, new HashSet<>(result));
        var random = new Random(42);
        for (int i = 0; i < 8; i++) {
            Collections.shuffle(relays, random);
            assertEquals(result, triangulate(relays));
        }
    }

    @Test
    void mobileRelayCanJoinAndLeaveTheDemoWithoutFlippingItsFourDiagonals() {
        var fixed = new ArrayList<Sphere>();
        for (int x = -4; x <= 4; x += 4) {
            for (int z = 7; z <= 15; z += 4) {
                fixed.add(new Sphere(new Vec3(x, 0, z), 3));
            }
        }
        var grid = triangulate(fixed);
        assertEquals(16, grid.size());
        var eastCorner = new Sphere(new Vec3(4, 0, 7), 3);
        for (int tick = 0; tick < 160; tick++) {
            var all = new ArrayList<>(fixed);
            double y = 0.2 + 0.6f / 2 - 0.5;
            var drone = new Sphere(new Vec3(9 + 4 * Math.sin(2 * Math.PI * tick / 160), y, 9), 2.5);
            all.add(drone);
            var edges = triangulate(all);
            assertTrue(edges.containsAll(grid));
            assertEquals(eastCorner.intersects(drone) ? 18 : 16, edges.size());
        }
    }

    @Test
    void onlyBreaksTiesAndDoesNotForceTheLongDiagonal() {
        var a = new Sphere(Vec3.ZERO, 3);
        var b = a.at(new Vec3(0, 0, 2));
        var c = a.at(new Vec3(2, 0, 0));
        var d = a.at(new Vec3(2, 0, 3));
        var edges = triangulate(List.of(d, b, a, c));
        assertEquals(5, edges.size());
        assertTrue(edges.contains(new LineSegment(b.center(), c.center())));
        assertFalse(edges.contains(new LineSegment(a.center(), d.center())));
    }

    @Test
    void inclinedRectangleAndStackedPointsDoNotNeedAHeightOffset() {
        var a = new Sphere(new Vec3(-3, 1, -4), 3);
        var b = a.at(a.center().add(2, 0, 2));
        var c = a.at(a.center().add(0, 2, 0));
        var d = a.at(a.center().add(2, 2, 2));
        var edges = triangulate(List.of(b, d, c, a));
        assertEquals(5, edges.size());
        assertTrue(edges.contains(new LineSegment(a.center(), d.center())));
        var top = a.at(c.center().add(0, 1, 0));
        assertEquals(List.of(new LineSegment(a.center(), c.center()), new LineSegment(c.center(), top.center())),
            triangulate(List.of(top, a, c, a)));
    }

    @Test
    void exactOverlapIsRequiredEvenForTwoSitesOrMultipleRelaysAtOneSite() {
        var left = new Sphere(Vec3.ZERO, 2.5);
        assertTrue(triangulate(List.of()).isEmpty());
        assertTrue(triangulate(List.of(left, left)).isEmpty());
        assertTrue(triangulate(List.of(left, left.at(new Vec3(-0.0, 0, 0)))).isEmpty());
        var right = new Sphere(new Vec3(5.5, 0, 0), 3);
        assertTrue(triangulate(List.of(left, right)).isEmpty());
        var larger = new Sphere(left.center(), 3);
        assertEquals(List.of(new LineSegment(left.center(), right.center())), triangulate(List.of(left, right, larger)));
        var thin = new OrientedBox(Vec3.ZERO, new Vec3(3, 0.2, 0.2), new Quaterniond().rotationY(Math.PI / 4));
        var outside = new Sphere(new Vec3(1.5, 0, 1.5), 0.5);
        assertTrue(thin.bounds().intersects(outside.bounds()));
        assertTrue(triangulate(List.of(thin, outside)).isEmpty());
    }

    @Test
    void removingTheNonOverlappingDiagonalDoesNotRemoveTheSides() {
        var a = new Sphere(Vec3.ZERO, 3);
        for (int step : List.of(4, 5)) {
            var b = a.at(new Vec3(0, 0, step));
            var c = a.at(new Vec3(step, 0, 0));
            var d = a.at(new Vec3(step, 0, step));
            var edges = triangulate(List.of(c, a, b, d));
            assertEquals(step == 4 ? 5 : 4, edges.size());
            assertEquals(step == 4, edges.contains(new LineSegment(a.center(), d.center())));
        }
    }
}
