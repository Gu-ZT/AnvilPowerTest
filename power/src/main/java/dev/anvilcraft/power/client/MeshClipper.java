package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.anvilcraft.power.client.ClippingPlane.EPSILON;

/// 从单个凸体的面与边框中裁去邻居遮挡的部分，并沿真实切口补画交线。
final class MeshClipper {
    private final List<RangeSolid> neighbors;
    private final List<LineSegment> edges = new ArrayList<>();

    MeshClipper(List<RangeSolid> neighbors) {
        this.neighbors = neighbors;
    }

    RangeMesh clip(RangeSolid owner) {
        List<List<Vec3>> visible = owner.mesh.faces();
        for (int i = 0; i < this.neighbors.size() && !visible.isEmpty(); i++) {
            RangeSolid cutter = this.neighbors.get(i);
            List<List<Vec3>> remaining = new ArrayList<>();
            for (List<Vec3> polygon : visible) {
                this.subtract(polygon, owner.index < cutter.index, cutter, remaining, i + 1);
            }
            visible = remaining;
        }
        for (LineSegment edge : owner.mesh.edges()) {
            this.clipLine(edge, owner.index, 0);
        }
        return new RangeMesh(visible, this.edges);
    }

    /// 先求面与凸体的交多边形。只沿交多边形真正用到的切平面切出外侧片，
    /// 避免把球的数百个无限延伸平面都刻到同一张盒面上。
    private void subtract(List<Vec3> polygon, boolean first, RangeSolid cutter, List<List<Vec3>> output, int next) {
        if (cutter.range instanceof Sphere sphere) {
            // 共享端点的面片多数完全位于球外或内切球内，不必遍历所有球面片。
            Vec3 center = sphere.center();
            Vec3 axis = polygon.getFirst().subtract(center);
            double limit = axis.length() * (sphere.radius() + EPSILON);
            boolean outside = true;
            boolean hidden = true;
            for (Vec3 vertex : polygon) {
                outside = outside && axis.dot(vertex.subtract(center)) > limit;
                hidden = hidden && center.distanceToSqr(vertex) < cutter.innerRadiusSquared;
            }
            if (hidden) {
                return;
            }
            if (outside) {
                output.add(polygon);
                return;
            }
        }
        List<Vec3> inside = polygon;
        List<ClippingPlane> cuts = new ArrayList<>();
        for (ClippingPlane plane : cutter.planes) {
            boolean hasInside = false;
            boolean hasOutside = false;
            for (Vec3 vertex : inside) {
                double distance = plane.distance(vertex);
                hasInside = hasInside || distance < -EPSILON;
                hasOutside = hasOutside || distance > EPSILON;
            }
            // 同向共面时，优先保留排在前面的那一张，不沿平面拼接处画折痕。
            if (!hasInside && (hasOutside || first)) {
                output.add(polygon);
                return;
            }
            if (hasInside && hasOutside) {
                cuts.add(plane);
                inside = clipPolygon(inside, plane, true);
            }
        }
        if (inside.size() < 3) {
            output.add(polygon);
            return;
        }
        List<Vec3> rest = polygon;
        for (ClippingPlane cut : cuts) {
            Vec3 start = inside.getLast();
            for (Vec3 end : inside) {
                if (liesOnPlane(start, end, cut)) {
                    // 只在一侧发出真实交线。之前的遮挡已在 polygon 上裁掉，之后的还要继续裁。
                    if (first) {
                        this.clipLine(new LineSegment(start, end), -1, next);
                    }
                    List<Vec3> outside = clipPolygon(rest, cut, false);
                    if (outside.size() >= 3) {
                        output.add(outside);
                    }
                    rest = clipPolygon(rest, cut, true);
                    break;
                }
                start = end;
            }
        }
    }

    private static boolean liesOnPlane(Vec3 start, Vec3 end, ClippingPlane plane) {
        return Math.abs(plane.distance(start)) <= EPSILON
            && Math.abs(plane.distance(end)) <= EPSILON
            && start.distanceToSqr(end) > EPSILON * EPSILON;
    }

    private static List<Vec3> clipPolygon(List<Vec3> polygon, ClippingPlane plane, boolean keepInside) {
        if (polygon.isEmpty()) {
            return polygon;
        }
        List<Vec3> result = new ArrayList<>(polygon.size() + 1);
        Vec3 start = polygon.getLast();
        double startDistance = plane.distance(start);
        for (Vec3 end : polygon) {
            double endDistance = plane.distance(end);
            if ((startDistance < -EPSILON && endDistance > EPSILON) || (startDistance > EPSILON && endDistance < -EPSILON)) {
                result.add(start.lerp(end, startDistance / (startDistance - endDistance)));
            }
            double signedDistance = keepInside ? endDistance : -endDistance;
            if (signedDistance <= EPSILON) {
                result.add(end);
            }
            start = end;
            startDistance = endDistance;
        }
        return result;
    }

    /// 在每个凸体中至多有一段被遮挡。共面内部的棱也删除，完全重合的棱只保留一份。
    private void clipLine(LineSegment edge, int owner, int firstNeighbor) {
        Vec3 start = edge.start();
        Vec3 end = edge.end();
        nextSolid: for (int i = firstNeighbor; i < this.neighbors.size(); i++) {
            RangeSolid solid = this.neighbors.get(i);
            if (solid.range instanceof Sphere sphere) {
                Vec3 center = sphere.center();
                if (center.distanceToSqr(start) < solid.innerRadiusSquared && center.distanceToSqr(end) < solid.innerRadiusSquared) {
                    return;
                }
                Vec3 delta = end.subtract(start);
                double nearest = Math.clamp(delta.dot(center.subtract(start)) / delta.lengthSqr(), 0.0, 1.0);
                if (center.distanceToSqr(start.lerp(end, nearest)) > sphere.radius() * sphere.radius() + EPSILON) {
                    continue;
                }
            }
            double enter = 0;
            double exit = 1;
            int shared = 0;
            for (ClippingPlane plane : solid.planes) {
                double startDistance = plane.distance(start);
                double endDistance = plane.distance(end);
                if (startDistance > EPSILON && endDistance > EPSILON) {
                    continue nextSolid;
                }
                if (Math.abs(startDistance) <= EPSILON && Math.abs(endDistance) <= EPSILON) {
                    shared++;
                }
                if (startDistance > EPSILON) {
                    enter = Math.max(enter, startDistance / (startDistance - endDistance));
                }
                if (endDistance > EPSILON) {
                    exit = Math.min(exit, startDistance / (startDistance - endDistance));
                }
                if (exit - enter <= EPSILON) {
                    continue nextSolid;
                }
            }
            if (shared >= 2 && owner < solid.index) {
                continue;
            }
            if (enter > EPSILON) {
                this.clipLine(new LineSegment(start, start.lerp(end, enter)), owner, i + 1);
            }
            if (exit >= 1 - EPSILON) {
                return;
            }
            start = start.lerp(end, exit);
        }
        if (start.distanceToSqr(end) > EPSILON * EPSILON) {
            this.edges.add(new LineSegment(start, end));
        }
    }
}
