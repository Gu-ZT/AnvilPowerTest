package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeMeshTest {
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
            for (Vec3 vertex : face) assertEquals(1, vertex.length(), 1e-6);
        }
        assertEquals(12, RangeMesh.BOX.edges().size());
        assertEquals(6, RangeMesh.BOX.faces().size());
    }

    @Test
    void alignedBoxesLeaveNoInteriorFacesOrFlatJoinLines() {
        var a = OrientedBox.cube(Vec3.ZERO, 1);
        var b = a.at(new Vec3(1, 0, 0));
        RangeMesh mesh = MeshUnion.build(List.of(a, b));
        assertEquals(32, area(mesh), 1e-6);
        assertEquals(28, length(mesh), 1e-6);
        for (var edge : mesh.edges()) {
            Vec3 p = edge.start().lerp(edge.end(), 0.5);
            int boundaries = (p.x == -1 || p.x == 2 ? 1 : 0) + (Math.abs(p.y) == 1 ? 1 : 0) + (Math.abs(p.z) == 1 ? 1 : 0);
            assertEquals(2, boundaries);
        }
    }

    @Test
    void nestedAndCoincidentSolidsAreDrawnOnlyOnce() {
        var box = OrientedBox.cube(Vec3.ZERO, 2);
        var ball = new Sphere(Vec3.ZERO, 1);
        var mesh = MeshUnion.build(List.of(box, ball, box));
        assertEquals(96, area(mesh), 1e-6);
        assertEquals(48, length(mesh), 1e-6);
        var twin = MeshUnion.build(List.of(ball, ball));
        assertEquals(area(RangeMesh.SPHERE), area(twin), 1e-6);
        assertEquals(length(RangeMesh.SPHERE), length(twin), 1e-6);
    }

    @Test
    void sphereCutIntoBoxMakesAClosedRimAndNoHiddenWires() {
        var box = OrientedBox.cube(Vec3.ZERO, 2);
        var sphere = new Sphere(new Vec3(2.4, 0, 0), 1);
        for (var mesh : List.of(MeshUnion.build(List.of(box, sphere)), MeshUnion.build(List.of(sphere, box)))) {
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
        var mesh = MeshUnion.build(List.of(a, b, c));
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
        var mesh = MeshUnion.build(List.of(a, b));
        long creases = mesh.edges().stream().filter(e -> Math.abs(e.direction().y) > 0.999
            && Math.abs(Math.min(Math.abs(e.start().x), Math.abs(e.start().z)) - (Math.sqrt(2) - 1)) < 1e-6).count();
        assertEquals(8, creases);
        assertEquals(32 - 16 * (Math.sqrt(2) - 1) + 16 * (Math.sqrt(2) - 1) * (Math.sqrt(2) - 1), area(mesh), 1e-6);
    }

    private static double length(RangeMesh.Edge e) {
        return e.start().distanceTo(e.end());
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
