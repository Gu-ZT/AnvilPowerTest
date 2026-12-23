package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.Sphere;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LinkCullingTest {
    @Test
    void keepsCrossingSegmentsAndOrderWithBothStorageLayouts() {
        var camera = new Vec3(28_000_000, 150, -28_000_000);
        var view = new Frustum(new Matrix4f(), new Matrix4f());
        view.prepare(camera.x, camera.y, camera.z);
        var first = new LineSegment(camera.add(-8, 0, 0), camera.add(8, 0, 0));
        var second = new LineSegment(camera.add(1.25, 0, 0), camera.add(10, 0, 0));
        var third = new LineSegment(camera.add(0, -8, 0), camera.add(0, 8, 0));
        var flat = new ProjectedLinks(new Vec3[]{first.start(), first.end(), second.start(), second.end(), third.start(), third.end()}, 3);
        for (var links : List.of(flat, List.of(first, second, third))) {
            var grid = new GridRenderState(RangeMesh.EMPTY, links, 0, 0);
            var partial = grid.cullLinks(view, 0);
            assertEquals(2, partial.linkCount());
            assertEquals(0, partial.nextLink(0));
            assertEquals(2, partial.nextLink(1));
            assertSame(grid, grid.cullLinks(view, 0.5));
            assertSame(partial, partial.cullLinks(view, 0));
            assertEquals(List.of(first, second, third), links);
        }
    }

    @Test
    void movingCameraDoesNotChangeCachedTopologyOrEarlierFrames() {
        var renderer = new PowerRangeRenderer();
        var view = new Frustum(new Matrix4f(), new Matrix4f());
        var points = List.of(new RelayPoint(10, new Sphere(new Vec3(-3, 0, 0), 4)),
            new RelayPoint(11, new Sphere(new Vec3(3, 0, 0), 4)), new RelayPoint(12, new Sphere(new Vec3(6, 0, 0), 4)));
        var frame = renderer.extractAnalytic(Map.of(1L, List.of(points.getFirst().range())), Map.of(1L, points), Set.of(), 1, 0);
        var partial = frame.cullLinks(view, 0);
        assertEquals(1, partial.linkCount());
        assertSame(frame.surfaces.getFirst(), partial.surfaces.getFirst());
        view.prepare(20, 0, 0);
        assertEquals(0, frame.cullLinks(view, 0).linkCount());
        assertEquals(1, partial.linkCount());
        assertEquals(2, frame.linkCount());
        assertEquals(2, renderer.extractAnalytic(Map.of(1L, List.of()), Map.of(1L, points), Set.of(), 1, 0).linkCount());
        assertThrows(IllegalArgumentException.class, () -> frame.cullLinks(view, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> frame.cullLinks(view, -0.01));
    }
}
