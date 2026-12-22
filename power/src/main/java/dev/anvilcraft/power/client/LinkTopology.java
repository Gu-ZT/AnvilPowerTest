package dev.anvilcraft.power.client;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.PowerRange;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/// 仅保存端点下标和重合站点链。缓存候选边而非相交结果，以便本帧重新判断范围。
final class LinkTopology {
    private final int[] endpoints;
    private final int[] duplicate;

    LinkTopology(List<RelayPoint> points) {
        this.duplicate = new int[points.size()];
        var heads = new Object2IntOpenHashMap<Vec3>(points.size());
        heads.defaultReturnValue(-1);
        for (int i = 0; i < points.size(); i++) {
            this.duplicate[i] = heads.put(points.get(i).range().center().add(0.0), i);
        }
        List<LineSegment> candidates = DelaunayTriangulator.candidates(heads.keySet());
        this.endpoints = new int[2 * candidates.size()];
        int i = 0;
        for (var edge : candidates) {
            this.endpoints[i++] = heads.getInt(edge.start());
            this.endpoints[i++] = heads.getInt(edge.end());
        }
    }

    List<LineSegment> project(List<RelayPoint> points) {
        Vec3[] vertices = new Vec3[this.endpoints.length];
        int count = 0;
        for (int k = 0; k < this.endpoints.length; k += 2) {
            if (this.connect(vertices, count, points, this.endpoints[k], this.endpoints[k + 1])) {
                count++;
            }
        }
        return new ProjectedLinks(vertices, count);
    }

    private boolean connect(Vec3[] vertices, int count, List<RelayPoint> points, int a, int b) {
        for (int i = a; i >= 0; i = this.duplicate[i]) {
            PowerRange start = points.get(i).range();
            for (int j = b; j >= 0; j = this.duplicate[j]) {
                PowerRange end = points.get(j).range();
                if (start.intersects(end) && start.center().distanceToSqr(end.center()) > 0) {
                    vertices[2 * count] = start.center();
                    vertices[2 * count + 1] = end.center();
                    return true;
                }
            }
        }
        return false;
    }
}
