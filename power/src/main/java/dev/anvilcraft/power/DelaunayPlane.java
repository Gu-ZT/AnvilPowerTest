package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/// 真正的二维空腔。将世界字典序的首个变化轴投到平面，保持插入顺序及共圆时的对角线规则。
final class DelaunayPlane {
    private static final int SUPER_VERTICES = 3;
    private final List<Vec3> points;
    private final List<DelaunayTriangle> active = new ArrayList<>();
    private final DelaunayEdges edges;

    DelaunayPlane(List<Vec3> centers, Vec3 normal) {
        this.points = new ArrayList<>(centers.size() + SUPER_VERTICES);
        this.edges = new DelaunayEdges(centers, SUPER_VERTICES);
        Vec3 origin = centers.getFirst();
        Vec3 axis = origin.x == centers.getLast().x ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 v = normal.cross(axis);
        if (v.lengthSqr() == 0) {
            v = new Vec3(0, 0, 1);
        }
        v = v.scale(1 / v.length());
        final Vec3 u = v.cross(normal);
        double extent = 0;
        for (Vec3 center : centers) {
            extent = Math.max(extent, origin.distanceToSqr(center));
        }
        double size = 64 * Math.sqrt(extent);
        this.points.add(new Vec3(-size, -size, 0));
        this.points.add(new Vec3(size, -size, 0));
        this.points.add(new Vec3(0, size, 0));
        for (Vec3 center : centers) {
            Vec3 delta = center.subtract(origin);
            this.points.add(new Vec3(delta.dot(u), delta.dot(v), 0));
        }
    }

    List<LineSegment> triangulate() {
        this.add(0, 1, 2);
        var boundary = new LongOpenHashSet();
        for (int i = SUPER_VERTICES; i < this.points.size(); i++) {
            Vec3 next = this.points.get(i);
            boundary.clear();
            for (int j = this.active.size() - 1; j >= 0; j--) {
                var cell = this.active.get(j);
                if (cell.right() < next.x) {
                    this.finish(cell);
                } else if (cell.contains(next)) {
                    cell.toggle(boundary);
                } else {
                    continue;
                }
                this.active.set(j, this.active.getLast());
                this.active.removeLast();
            }
            var it = boundary.iterator();
            while (it.hasNext()) {
                long key = it.nextLong();
                this.add((int) (key >>> 32), (int) key, i);
            }
        }
        this.active.forEach(this::finish);
        return this.edges.lines();
    }

    private void finish(DelaunayTriangle t) {
        this.edges.add(t.a(), t.b());
        this.edges.add(t.a(), t.c());
        this.edges.add(t.b(), t.c());
    }

    private void add(int a, int b, int c) {
        Vec3 base = this.points.get(c);
        Vec3 u = this.points.get(a).subtract(base);
        Vec3 v = this.points.get(b).subtract(base);
        double det = u.x * v.y - u.y * v.x;
        if (Math.abs(det) <= 1e-13 * Math.sqrt(u.lengthSqr() * v.lengthSqr())) {
            return;
        }
        double dx = (u.lengthSqr() * v.y - v.lengthSqr() * u.y) / det;
        double dy = (v.lengthSqr() * u.x - u.lengthSqr() * v.x) / det;
        double right = base.x + (dx + Math.sqrt(dx * dx + dy * dy) * 1.000000001) * 0.5;
        this.active.add(new DelaunayTriangle(a, b, c, base, dx, dy, right));
    }
}
