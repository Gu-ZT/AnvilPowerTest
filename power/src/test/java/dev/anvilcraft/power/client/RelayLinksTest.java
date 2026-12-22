package dev.anvilcraft.power.client;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelayLinksTest {
    @Test
    void doesNotWaitOrQueueEveryFrameAndRejectsReplacedMembers() {
        var jobs = new ArrayDeque<Runnable>();
        var cache = new RelayLinks(jobs::add);
        var points = new ArrayList<RelayPoint>();
        for (int i = 0; i < 120; i++) {
            points.add(new RelayPoint(i, new Sphere(new Vec3(i, 0, 0), 0.75)));
        }
        assertTrue(cache.extract(points, 0).isEmpty());
        assertTrue(cache.extract(points, 1).isEmpty());
        assertEquals(1, jobs.size());
        jobs.remove().run();
        var original = cache.extract(points, 2);
        assertEquals(119, original.size());
        points.set(0, new RelayPoint(0, new Sphere(new Vec3(-4, 0, 0), 0.75)));
        assertEquals(118, cache.extract(points, 3).size());
        points.set(0, new RelayPoint(0, new Sphere(new Vec3(0.1, 0, 0), 0.75)));
        var moved = cache.extract(points, 4);
        assertEquals(119, moved.size());
        assertEquals(0.1, moved.getFirst().start().x);
        assertEquals(0, original.getFirst().start().x);
        assertEquals(1, jobs.size());
        points.set(0, new RelayPoint(999, points.getFirst().range()));
        assertTrue(cache.extract(points, 4).isEmpty());
        jobs.remove().run();
        assertTrue(cache.extract(points, 4).isEmpty());
        jobs.remove().run();
        assertEquals(moved, cache.extract(points, 4));
        assertTrue(cache.extract(List.of(), 5).isEmpty());
    }

    @Test
    void testsCurrentShapesIncludingMultipleRelaysAtTheSameSite() {
        var points = List.of(new RelayPoint(0, new Sphere(Vec3.ZERO, 3)), new RelayPoint(1, new Sphere(Vec3.ZERO, 1)),
            new RelayPoint(2, new Sphere(new Vec3(5, 0, 0), 2.5)));
        var cache = new RelayLinks();
        var edges = cache.extract(points, 1);
        assertEquals(1, edges.size());
        assertEquals(DelaunayTriangulator.triangulate(points.stream().map(RelayPoint::range).toList()), edges);
    }
}
