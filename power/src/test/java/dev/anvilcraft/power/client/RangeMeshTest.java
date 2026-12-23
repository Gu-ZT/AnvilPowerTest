package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeMeshTest {
    @Test
    void extensionMeshesFreezeNestedGeometry() {
        var polygon = new ArrayList<>(RangeMesh.BOX.faces().getFirst());
        var faces = new ArrayList<List<Vec3>>();
        faces.add(polygon);
        var lines = new ArrayList<>(RangeMesh.BOX.edges());
        final var mesh = new RangeMesh(faces, lines);
        polygon.clear();
        faces.clear();
        lines.clear();
        assertEquals(RangeMesh.BOX.faces().getFirst(), mesh.faces().getFirst());
        assertEquals(RangeMesh.BOX.edges(), mesh.edges());
    }

    @Test
    void movingRelayReclipsOnlyItsOldAndNewNeighborhoods() {
        var cache = new MeshUnion();
        var left = OrientedBox.cube(Vec3.ZERO, 2);
        var center = left.at(new Vec3(3, 0, 0));
        var right = left.at(new Vec3(6, 0, 0));
        var mobile = new Sphere(new Vec3(8, 0, 0), 2.5);
        var first = cache.build(List.of(left, center, right, mobile));
        var next = mobile.at(new Vec3(5.5, 0, 0));
        var moved = cache.build(List.of(left, center, right, next));
        assertSame(first.faces().getFirst(), moved.faces().getFirst());
        assertSame(moved, cache.build(List.of(left, center, right, next)));
        assertEquals(new MeshUnion().build(List.of(left, center, right, mobile)), first);
        assertEquals(new MeshUnion().build(List.of(left, center, right, next)), moved);
        assertEquals(new MeshUnion().build(List.of(left, right, next)), cache.build(List.of(left, right, next)));
        assertEquals(new MeshUnion().build(List.of(right, left, center)), cache.build(List.of(right, left, center)));
    }

    @Test
    void wireframeLiesOnTheSameSurfaceAsTheStripes() {
        for (RangeMesh mesh : new RangeMesh[]{RangeMesh.BOX, RangeMesh.SPHERE}) {
            var vertices = mesh.faces().stream().flatMap(List::stream).collect(Collectors.toSet());
            for (var edge : mesh.edges()) {
                assertTrue(vertices.contains(edge.start()));
                assertTrue(vertices.contains(edge.end()));
                assertEquals(1, edge.direction().length(), 1e-6);
            }
        }
        for (var face : RangeMesh.SPHERE.faces()) {
            for (Vec3 vertex : face) {
                assertEquals(1, vertex.length(), 1e-6);
            }
        }
        assertEquals(Vec3.ZERO, new LineSegment(Vec3.ZERO, Vec3.ZERO).direction());
        assertEquals(12, RangeMesh.BOX.edges().size());
        assertEquals(6, RangeMesh.BOX.faces().size());
    }

    @Test
    void alignedBoxesLeaveNoInteriorFacesOrFlatJoinLines() {
        var a = OrientedBox.cube(Vec3.ZERO, 1);
        var b = a.at(new Vec3(1, 0, 0));
        RangeMesh mesh = new MeshUnion().build(List.of(a, b));
        assertEquals(32, area(mesh), 1e-6);
        assertEquals(28, length(mesh), 1e-6);
        for (var edge : mesh.edges()) {
            Vec3 midpoint = edge.start().lerp(edge.end(), 0.5);
            int boundaries = 0;
            if (midpoint.x == -1 || midpoint.x == 2) {
                boundaries++;
            }
            if (Math.abs(midpoint.y) == 1) {
                boundaries++;
            }
            if (Math.abs(midpoint.z) == 1) {
                boundaries++;
            }
            assertEquals(2, boundaries);
        }
    }

    @Test
    void nestedAndCoincidentSolidsAreDrawnOnlyOnce() {
        var box = OrientedBox.cube(Vec3.ZERO, 2);
        var ball = new Sphere(Vec3.ZERO, 1);
        var mesh = new MeshUnion().build(List.of(box, ball, box));
        assertEquals(96, area(mesh), 1e-6);
        assertEquals(48, length(mesh), 1e-6);
        var twin = new MeshUnion().build(List.of(ball, ball));
        assertEquals(area(RangeMesh.SPHERE), area(twin), 1e-6);
        assertEquals(length(RangeMesh.SPHERE), length(twin), 1e-6);
    }

    @Test
    void sphereCutIntoBoxMakesAClosedRimAndNoHiddenWires() {
        var box = OrientedBox.cube(Vec3.ZERO, 2);
        var sphere = new Sphere(new Vec3(2.4, 0, 0), 1);
        for (var mesh : List.of(new MeshUnion().build(List.of(box, sphere)), new MeshUnion().build(List.of(sphere, box)))) {
            var rim = mesh.edges().stream().filter(e -> Math.abs(e.start().x - 2) < 1e-6
                && Math.abs(e.end().x - 2) < 1e-6 && e.start().distanceTo(sphere.center()) < 1.01).toList();
            assertTrue(rim.size() >= 16);
            assertEquals(2 * Math.PI * Math.sqrt(1 - 0.4 * 0.4), rim.stream().mapToDouble(RangeMeshTest::length).sum(), 0.1);
            for (var edge : mesh.edges()) {
                Vec3 mid = edge.start().lerp(edge.end(), 0.5);
                assertFalse(Math.abs(mid.x) < 2 - 1e-6 && Math.abs(mid.y) < 2 - 1e-6 && Math.abs(mid.z) < 2 - 1e-6);
            }
            for (var face : mesh.faces()) {
                Vec3 mid = face.stream().reduce(Vec3.ZERO, Vec3::add).scale(1d / face.size());
                assertTrue(mid.distanceTo(sphere.center()) > 0.98);
            }
        }
    }

    @Test
    void sphereIntersectionIsTrimmedByAThirdShape() {
        var a = new Sphere(new Vec3(-1, 0, 0), 2);
        var b = new Sphere(new Vec3(1, 0, 0), 2);
        var c = OrientedBox.cube(new Vec3(0, 2, 0), 1);
        var mesh = new MeshUnion().build(List.of(a, b, c));
        assertTrue(mesh.edges().stream().anyMatch(e -> Math.abs(e.start().x) < 1e-6 && Math.abs(e.end().x) < 1e-6));
        for (var edge : mesh.edges()) {
            Vec3 mid = edge.start().lerp(edge.end(), 0.5);
            assertTrue(mid.distanceTo(a.center()) >= 1.97 && mid.distanceTo(b.center()) >= 1.97);
            assertFalse(Math.abs(mid.x) < 0.999 && Math.abs(mid.y - 2) < 0.999 && Math.abs(mid.z) < 0.999);
        }
    }

    @Test
    void rotatedBoxesMakeNewCreasesNotTessellationDiagonals() {
        var a = OrientedBox.cube(Vec3.ZERO, 1);
        var b = new OrientedBox(Vec3.ZERO, a.halfSize(), new Quaterniond().rotationY(Math.PI / 4));
        var mesh = new MeshUnion().build(List.of(a, b));
        long creases = mesh.edges().stream().filter(e -> Math.abs(e.direction().y) > 0.999
            && Math.abs(Math.min(Math.abs(e.start().x), Math.abs(e.start().z)) - (Math.sqrt(2) - 1)) < 1e-6).count();
        assertEquals(8, creases);
        assertEquals(32 - 16 * (Math.sqrt(2) - 1) + 16 * (Math.sqrt(2) - 1) * (Math.sqrt(2) - 1), area(mesh), 1e-6);
    }

    private static double length(LineSegment edge) {
        return edge.start().distanceTo(edge.end());
    }

    private static double length(RangeMesh mesh) {
        return mesh.edges().stream().mapToDouble(RangeMeshTest::length).sum();
    }

    private static double area(RangeMesh mesh) {
        double result = 0;
        for (var face : mesh.faces()) {
            Vec3 a = face.getFirst();
            for (int i = 1; i + 1 < face.size(); i++) {
                result += face.get(i).subtract(a).cross(face.get(i + 1).subtract(a)).length() * 0.5;
            }
        }
        return result;
    }
}
