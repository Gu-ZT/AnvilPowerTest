package dev.anvilcraft.power.client;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelayLinksTest {
    private static List<LineSegment> extract(RelayLinks cache, List<RelayPoint> points, long tick) {
        cache.prepare(points, tick);
        return cache.project(points);
    }

    @Test
    void completionDuringShellExtractionCanBeDrawnInTheSameFrame() {
        var jobs = new ArrayDeque<Runnable>();
        var cache = new RelayLinks(jobs::add);
        var points = new ArrayList<RelayPoint>();
        for (int i = 0; i < 120; i++) {
            points.add(new RelayPoint(i, new Sphere(new Vec3(i, 0, 0), 0.75)));
        }
        cache.prepare(points, 10);
        jobs.remove().run();
        var first = cache.project(points);
        assertEquals(119, first.size());
        assertEquals(Vec3.ZERO, first.getFirst().start());
        points.set(0, new RelayPoint(0, new Sphere(new Vec3(-4, 0, 0), 0.75)));
        assertEquals(118, extract(cache, points, 10).size());
        assertEquals(Vec3.ZERO, first.getFirst().start());
        assertTrue(jobs.isEmpty());
    }

    @Test
    void doesNotWaitOrQueueEveryFrameAndRejectsReplacedMembers() {
        var jobs = new ArrayDeque<Runnable>();
        var cache = new RelayLinks(jobs::add);
        var points = new ArrayList<RelayPoint>();
        for (int i = 0; i < 120; i++) {
            points.add(new RelayPoint(i, new Sphere(new Vec3(i, 0, 0), 0.75)));
        }
        assertTrue(extract(cache, points, 0).isEmpty());
        assertTrue(extract(cache, points, 1).isEmpty());
        assertEquals(1, jobs.size());
        jobs.remove().run();
        var original = extract(cache, points, 2);
        assertEquals(119, original.size());
        points.set(0, new RelayPoint(0, new Sphere(new Vec3(-4, 0, 0), 0.75)));
        assertEquals(118, extract(cache, points, 3).size());
        points.set(0, new RelayPoint(0, new Sphere(new Vec3(0.1, 0, 0), 0.75)));
        var moved = extract(cache, points, 4);
        assertEquals(119, moved.size());
        assertEquals(0.1, moved.getFirst().start().x);
        assertEquals(0, original.getFirst().start().x);
        assertEquals(1, jobs.size());
        points.set(0, new RelayPoint(999, points.getFirst().range()));
        assertTrue(extract(cache, points, 4).isEmpty());
        jobs.remove().run();
        assertTrue(extract(cache, points, 4).isEmpty());
        jobs.remove().run();
        assertEquals(moved, extract(cache, points, 4));
        assertTrue(extract(cache, List.of(), 5).isEmpty());
    }

    @Test
    void testsCurrentShapesIncludingMultipleRelaysAtTheSameSite() {
        var points = List.of(new RelayPoint(0, new Sphere(Vec3.ZERO, 3)), new RelayPoint(1, new Sphere(Vec3.ZERO, 1)),
            new RelayPoint(2, new Sphere(new Vec3(5, 0, 0), 2.5)));
        var cache = new RelayLinks();
        var edges = extract(cache, points, 1);
        assertEquals(1, edges.size());
        assertEquals(DelaunayTriangulator.triangulate(points.stream().map(RelayPoint::range).toList()), edges);
    }
}
