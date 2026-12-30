package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Set;

class SupplySurfaceTest {
    @Test
    void twoIndependentUnionsShareOnlyCoincidentGeometry() {
        var box = OrientedBox.cube(Vec3.ZERO, 1);
        var overlapping = box.at(new Vec3(1, 0, 0));
        var supply = new MeshUnion().build(List.of(box, overlapping));
        var wire = new MeshUnion().build(List.of(box, overlapping, box.at(new Vec3(2, 0, 0))));
        var remainder = SharedSurface.remove(wire, supply);
        Assertions.assertEquals(32, area(supply), 1e-6);
        Assertions.assertEquals(12, area(remainder), 1e-6);
        for (var face : remainder.faces()) {
            Assertions.assertTrue(face.stream().allMatch(vertex -> vertex.x >= 2));
        }
        for (var edge : remainder.edges()) {
            Assertions.assertTrue(edge.start().x >= 2 && edge.end().x >= 2);
        }
        var inner = RangeMesh.of(OrientedBox.cube(Vec3.ZERO, 0.2));
        Assertions.assertEquals(area(inner), area(SharedSurface.remove(inner, wire)), 1e-6);
        var sphere = RangeMesh.of(new Sphere(Vec3.ZERO, 4));
        var coincident = SharedSurface.remove(sphere, sphere);
        Assertions.assertTrue(coincident.faces().isEmpty());
        Assertions.assertTrue(coincident.edges().isEmpty());
    }

    @Test
    void separateTreesPreserveStripedSupplyAndASingleRelayGraph() {
        var renderer = new PowerRangeRenderer();
        var first = new Sphere(Vec3.ZERO, 3);
        var second = new Sphere(new Vec3(4, 0, 0), 3);
        var a = new RelayPoint(1, first);
        var b = new RelayPoint(2, second);
        Map<Long, List<PowerRange>> supply = Map.of(42L, List.of(first, second));
        Map<Long, List<PowerRange>> wire = Map.of(42L, List.of(first, second, new Sphere(new Vec3(8, 0, 0), 4)));
        var relays = Map.of(42L, List.of(a, b));
        var frame = renderer.extractAnalytic(supply, wire, relays, Set.of(42L), 12, 0);
        Assertions.assertEquals(1, frame.linkCount());
        Assertions.assertEquals(2, frame.surfaces.size());
        var output = frame.surfaces.getFirst();
        var grid = frame.surfaces.getLast();
        Assertions.assertTrue(output.deficit());
        Assertions.assertFalse(grid.deficit());
        Assertions.assertEquals(output.rgb(), grid.rgb());
        var buffer = ByteBuffer.allocate(SurfaceWriter.bytes(5));
        var writer = new SurfaceWriter(buffer, Vec3.ZERO, 5);
        writer.write(output);
        writer.write(grid);
        int firstRoot = pointer(buffer, 4 + 5);
        int secondRoot = -pointer(buffer, 4 + 2 * SurfaceWriter.STRIDE + 5);
        Assertions.assertEquals(secondRoot, pointer(buffer, 4 + 6));
        Assertions.assertEquals(firstRoot, pointer(buffer, secondRoot + 1));
        Assertions.assertEquals(1, renderer.extractAnalytic(supply, supply, relays, Set.of(), 13, 0).surfaces.size());
        var alone = renderer.extractAnalytic(Map.of(), wire, relays, Set.of(), 14, 0);
        Assertions.assertEquals(1, alone.linkCount());
        Assertions.assertEquals(1, alone.surfaces.size());
        Assertions.assertTrue(alone.surfaces.getFirst().transmission());
        Assertions.assertEquals(0, alone.surfaces.getFirst().supplyCount());
        Assertions.assertEquals(1, renderer.extract(supply, wire, supply, Set.of(), 15, 0).linkCount());
    }

    private static int pointer(ByteBuffer bytes, int vector) {
        return (int) bytes.getFloat(vector * 16 + 12);
    }

    private static double area(RangeMesh mesh) {
        double sum = 0;
        for (var face : mesh.faces()) {
            Vec3 start = face.getFirst();
            for (int i = 2; i < face.size(); i++) {
                sum += face.get(i).subtract(start).cross(face.get(i - 1).subtract(start)).length() / 2;
            }
        }
        return sum;
    }
}
