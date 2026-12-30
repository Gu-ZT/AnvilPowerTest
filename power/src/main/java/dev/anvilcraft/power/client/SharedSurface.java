package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// 两层分别完成并集裁剪后，只从传电层扣除与供电层共面的区域和共线的边。
final class SharedSurface {
    private SharedSurface() {}

    static RangeMesh remove(RangeMesh wire, RangeMesh supply) {
        if (supply.faces().isEmpty() && supply.edges().isEmpty()) {
            return wire;
        }
        // 用法向和线段方向分桶，移动球网格无需逐面对比所有经纬面片。
        Map<Integer, List<List<Vec3>>> faces = new HashMap<>();
        for (var face : supply.faces()) {
            faces.computeIfAbsent(key(normal(face)), ignored -> new ArrayList<>()).add(face);
        }
        List<List<Vec3>> visible = new ArrayList<>();
        for (var face : wire.faces()) {
            Vec3 normal = normal(face);
            var plane = new ClippingPlane(face.getFirst(), normal);
            List<List<Vec3>> parts = List.of(face);
            for (var other : faces.getOrDefault(key(normal), List.of())) {
                if (other.stream().allMatch(vertex -> Math.abs(plane.distance(vertex)) <= ClippingPlane.EPSILON)) {
                    parts = subtract(parts, other);
                    if (parts.isEmpty()) {
                        break;
                    }
                }
            }
            visible.addAll(parts);
        }
        Map<Integer, List<LineSegment>> edges = new HashMap<>();
        for (var edge : supply.edges()) {
            edges.computeIfAbsent(key(edge.direction()), ignored -> new ArrayList<>()).add(edge);
        }
        List<LineSegment> lines = new ArrayList<>();
        for (var edge : wire.edges()) {
            Vec3 axis = edge.direction();
            List<LineSegment> parts = List.of(edge);
            for (var other : edges.getOrDefault(key(axis), List.of())) {
                if (axis.cross(other.start().subtract(edge.start())).lengthSqr() <= ClippingPlane.EPSILON * ClippingPlane.EPSILON
                    && axis.cross(other.end().subtract(edge.start())).lengthSqr() <= ClippingPlane.EPSILON * ClippingPlane.EPSILON) {
                    parts = subtract(parts, other, axis);
                }
            }
            lines.addAll(parts);
        }
        return new RangeMesh(visible, lines);
    }

    private static int key(Vec3 axis) {
        return (int) Math.round(1031 * Math.abs(axis.x) + 3019 * Math.abs(axis.y) + 1151 * Math.abs(axis.z));
    }

    private static Vec3 normal(List<Vec3> face) {
        Vec3 sum = Vec3.ZERO;
        Vec3 origin = face.getFirst();
        for (int i = 2; i < face.size(); i++) {
            sum = sum.add(face.get(i - 1).subtract(origin).cross(face.get(i).subtract(origin)));
        }
        return sum.lengthSqr() > 0 ? sum.scale(1 / sum.length()) : Vec3.ZERO;
    }

    private static List<List<Vec3>> subtract(List<List<Vec3>> parts, List<Vec3> cutter) {
        Vec3 normal = normal(cutter);
        List<List<Vec3>> result = new ArrayList<>();
        for (var part : parts) {
            var inside = part;
            Vec3 start = cutter.getLast();
            for (Vec3 end : cutter) {
                Vec3 axis = end.subtract(start).cross(normal);
                start = end;
                if (axis.length() <= ClippingPlane.EPSILON) {
                    continue;
                }
                var plane = new ClippingPlane(end, axis.scale(1 / axis.length()));
                var outside = MeshClipper.clipPolygon(inside, plane, false);
                if (outside.size() >= 3) {
                    result.add(outside);
                }
                inside = MeshClipper.clipPolygon(inside, plane, true);
                if (inside.size() < 3) {
                    break;
                }
            }
        }
        return result;
    }

    private static List<LineSegment> subtract(List<LineSegment> parts, LineSegment cutter, Vec3 axis) {
        List<LineSegment> result = new ArrayList<>();
        for (var part : parts) {
            double a = cutter.start().subtract(part.start()).dot(axis);
            double b = cutter.end().subtract(part.start()).dot(axis);
            double length = part.start().distanceTo(part.end());
            double from = Math.max(0, Math.min(a, b));
            double to = Math.min(length, Math.max(a, b));
            if (to - from <= ClippingPlane.EPSILON) {
                result.add(part);
                continue;
            }
            if (from > ClippingPlane.EPSILON) {
                result.add(new LineSegment(part.start(), part.start().add(axis.scale(from))));
            }
            if (to < length - ClippingPlane.EPSILON) {
                result.add(new LineSegment(part.start().add(axis.scale(to)), part.end()));
            }
        }
        return result;
    }
}
