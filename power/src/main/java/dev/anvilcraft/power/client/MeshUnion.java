package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import dev.anvilcraft.power.client.RangeMesh.Edge;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 凸多面体的外壳并集。只影响显示，电网连通判定仍使用解析球和有向盒。 */
final class MeshUnion {
    private static final double EPS = 1e-7;
    private final List<List<Vec3>> faces = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();

    private record Plane(Vec3 point, Vec3 normal) {
        static Plane of(List<Vec3> face, Vec3 center) {
            Vec3 a = face.getFirst();
            Vec3 n = face.get(1).subtract(a).cross(face.get(2).subtract(a));
            return new Plane(a, n.scale((n.dot(a.subtract(center)) > 0 ? 1 : -1) / n.length()));
        }

        double distance(Vec3 v) {
            return (v.x - point.x) * normal.x + (v.y - point.y) * normal.y + (v.z - point.z) * normal.z;
        }
    }

    private static final class Solid {
        final int index;
        final PowerRange range;
        final AABB bounds;
        final RangeMesh mesh;
        final List<Plane> planes;
        final double innerRadiusSq;

        Solid(int index, PowerRange range) {
            this.index = index;
            this.range = range;
            this.bounds = range.bounds();
            this.mesh = RangeMesh.of(range);
            planes = new ArrayList<>(mesh.faces().size());
            double radius = Double.POSITIVE_INFINITY;
            for (List<Vec3> face : mesh.faces()) {
                Plane plane = Plane.of(face, range.center());
                planes.add(plane);
                radius = Math.min(radius, -plane.distance(range.center()));
            }
            innerRadiusSq = Math.max(0, radius - EPS) * Math.max(0, radius - EPS);
        }
    }

    static RangeMesh build(List<PowerRange> ranges) {
        if (ranges.size() == 1) return RangeMesh.of(ranges.getFirst());
        List<Solid> solids = new ArrayList<>();
        // 盒面先切球体，即使切面恰好与球的整圈经纬线对齐，也能一次生成完整的交线。
        var ordered = new ArrayList<>(ranges);
        ordered.sort(Comparator.comparing(r -> r instanceof Sphere));
        for (PowerRange range : ordered) solids.add(new Solid(solids.size(), range));
        MeshUnion union = new MeshUnion();
        for (Solid solid : solids) {
            var neighbors = solids.stream().filter(other -> other != solid && solid.bounds.intersects(other.bounds)).toList();
            union.add(solid, neighbors);
        }
        return new RangeMesh(union.faces, union.edges);
    }

    private void add(Solid owner, List<Solid> neighbors) {
        List<List<Vec3>> visible = owner.mesh.faces();
        for (int i = 0; i < neighbors.size() && !visible.isEmpty(); i++) {
            Solid cutter = neighbors.get(i);
            List<List<Vec3>> remaining = new ArrayList<>();
            for (List<Vec3> polygon : visible) {
                subtract(polygon, owner.index < cutter.index, cutter, remaining, neighbors, i + 1);
            }
            visible = remaining;
        }
        faces.addAll(visible);
        for (Edge edge : owner.mesh.edges()) clipLine(edge, owner.index, neighbors, 0);
    }

    /**
     * 先求面与凸体的交多边形。只沿交多边形真正用到的切平面切出外侧片，
     * 避免把球的数百个无限延伸平面都刻到同一张盒面上。
     */
    private void subtract(List<Vec3> polygon, boolean first, Solid cutter, List<List<Vec3>> out,
                          List<Solid> neighbors, int next) {
        if (cutter.range instanceof Sphere sphere) {
            // 共享端点的面片多数完全位于球外或内切球内，不必遍历所有球面片。
            Vec3 center = sphere.center();
            Vec3 axis = polygon.getFirst().subtract(center);
            double limit = axis.length() * (sphere.radius() + EPS);
            boolean outside = true, hidden = true;
            for (Vec3 v : polygon) {
                outside &= axis.dot(v.subtract(center)) > limit;
                hidden &= center.distanceToSqr(v) < cutter.innerRadiusSq;
            }
            if (hidden) return;
            if (outside) {
                out.add(polygon);
                return;
            }
        }
        List<Vec3> inside = polygon;
        List<Plane> cuts = new ArrayList<>();

        for (Plane plane : cutter.planes) {
            boolean in = false, outside = false;
            for (Vec3 p : inside) {
                double d = plane.distance(p);
                in |= d < -EPS;
                outside |= d > EPS;
            }
            // 同向共面时，优先保留排在前面的那一张，不沿平面拼接处画折痕。
            if (!in && (outside || first)) {
                out.add(polygon);
                return;
            }
            if (in && outside) {
                cuts.add(plane);
                inside = clip(inside, plane, true);
            }
        }
        if (inside.size() < 3) {
            out.add(polygon);
            return;
        }
        List<Vec3> rest = polygon;
        for (Plane cut : cuts) {
            Vec3 a = inside.getLast();
            for (Vec3 b : inside) {
                if (Math.abs(cut.distance(a)) <= EPS && Math.abs(cut.distance(b)) <= EPS && a.distanceToSqr(b) > EPS * EPS) {
                    // 只在一侧发出真实交线。之前的遮挡已在 polygon 上裁掉，之后的还要继续裁。
                    if (first) clipLine(new Edge(a, b), -1, neighbors, next);
                    List<Vec3> outside = clip(rest, cut, false);
                    if (outside.size() >= 3) out.add(outside);
                    rest = clip(rest, cut, true);
                    break;
                }
                a = b;
            }
        }
    }

    private static List<Vec3> clip(List<Vec3> polygon, Plane plane, boolean inside) {
        if (polygon.isEmpty()) return polygon;
        List<Vec3> result = new ArrayList<>(polygon.size() + 1);
        Vec3 a = polygon.getLast();
        double da = plane.distance(a);
        for (Vec3 b : polygon) {
            double db = plane.distance(b);
            if ((da < -EPS && db > EPS) || (da > EPS && db < -EPS)) {
                result.add(a.lerp(b, da / (da - db)));
            }
            if (inside ? db <= EPS : db >= -EPS) result.add(b);
            a = b;
            da = db;
        }
        return result;
    }

    /** 在每个凸体中至多有一段被遮挡。共面内部的棱也删除，完全重合的棱只保留一份。 */
    private void clipLine(Edge edge, int owner, List<Solid> neighbors, int start) {
        Vec3 a = edge.start(), b = edge.end();
        outer: for (int i = start; i < neighbors.size(); i++) {
            Solid solid = neighbors.get(i);
            if (solid.range instanceof Sphere sphere) {
                Vec3 center = sphere.center();
                if (center.distanceToSqr(a) < solid.innerRadiusSq && center.distanceToSqr(b) < solid.innerRadiusSq) return;
                Vec3 ab = b.subtract(a);
                double t = Math.clamp(ab.dot(center.subtract(a)) / ab.lengthSqr(), 0.0, 1.0);
                if (center.distanceToSqr(a.lerp(b, t)) > sphere.radius() * sphere.radius() + EPS) continue;
            }
            double enter = 0, exit = 1;
            int shared = 0;
            for (Plane plane : solid.planes) {
                double da = plane.distance(a), db = plane.distance(b);
                if (da > EPS && db > EPS) continue outer;
                if (Math.abs(da) <= EPS && Math.abs(db) <= EPS) shared++;
                if (da > EPS) enter = Math.max(enter, da / (da - db));
                if (db > EPS) exit = Math.min(exit, da / (da - db));
                if (exit - enter <= EPS) continue outer;
            }
            if (shared >= 2 && owner < solid.index) continue;
            if (enter > EPS) clipLine(new Edge(a, a.lerp(b, enter)), owner, neighbors, i + 1);
            if (exit >= 1 - EPS) return;
            a = a.lerp(b, exit);
        }
        if (a.distanceToSqr(b) > EPS * EPS) edges.add(new Edge(a, b));
    }
}
