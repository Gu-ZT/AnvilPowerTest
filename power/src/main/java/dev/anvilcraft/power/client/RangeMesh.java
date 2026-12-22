package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** 世界坐标下的凸多边形和显式线段。球面片、经纬线和裁剪平面使用同一套顶点。 */
record RangeMesh(List<List<Vec3>> faces, List<Edge> edges) {
    static final RangeMesh BOX = box();
    static final RangeMesh SPHERE = sphere(32, 16);

    record Edge(Vec3 start, Vec3 end) {
        Vec3 direction() {
            Vec3 delta = end.subtract(start);
            return delta.scale(1 / delta.length());
        }
    }

    static RangeMesh of(PowerRange range) {
        return switch (range) {
            case OrientedBox box -> {
                Vec3 size = box.halfSize();
                Quaterniond rotation = box.rotation();
                yield BOX.transform(p -> {
                    var v = rotation.transform(new Vector3d(p.x * size.x, p.y * size.y, p.z * size.z));
                    return box.center().add(v.x, v.y, v.z);
                });
            }
            case Sphere sphere -> SPHERE.transform(p -> sphere.center().add(p.scale(sphere.radius())));
        };
    }

    private RangeMesh transform(UnaryOperator<Vec3> transform) {
        // 相邻面共享顶点，避免每一帧重复旋转同一顶点。
        var vertices = new java.util.IdentityHashMap<Vec3, Vec3>();
        UnaryOperator<Vec3> map = v -> vertices.computeIfAbsent(v, transform);
        List<List<Vec3>> polygons = new ArrayList<>(faces.size());
        for (var face : faces) {
            List<Vec3> points = new ArrayList<>(face.size());
            for (Vec3 vertex : face) points.add(map.apply(vertex));
            polygons.add(points);
        }
        List<Edge> lines = new ArrayList<>(edges.size());
        for (Edge edge : edges) lines.add(new Edge(map.apply(edge.start), map.apply(edge.end)));
        return new RangeMesh(polygons, lines);
    }

    private static RangeMesh box() {
        List<List<Vec3>> faces = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < corners.length; i++) {
            corners[i] = new Vec3((i & 1) == 0 ? -1 : 1, (i & 2) == 0 ? -1 : 1, (i & 4) == 0 ? -1 : 1);
        }
        for (int axis = 0; axis < 3; axis++) {
            int a = 1 << axis;
            int b = 1 << ((axis + 1) % 3);
            int c = 1 << ((axis + 2) % 3);
            for (int base : new int[]{0, a}) {
                faces.add(List.of(corners[base], corners[base | b], corners[base | b | c], corners[base | c]));
            }
            for (int base : new int[]{0, b, c, b | c}) {
                edges.add(new Edge(corners[base], corners[base | a]));
            }
        }
        return new RangeMesh(faces, edges);
    }

    private static RangeMesh sphere(int slices, int stacks) {
        List<List<Vec3>> faces = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        Vec3[][] rings = new Vec3[stacks + 1][slices];
        for (int i = 0; i <= stacks; i++) {
            double latitude = Math.PI * i / stacks;
            double radius = i == stacks ? 0 : Math.sin(latitude);
            for (int j = 0; j < slices; j++) {
                double longitude = 2 * Math.PI * j / slices;
                rings[i][j] = new Vec3(radius * Math.cos(longitude), Math.cos(latitude), radius * Math.sin(longitude));
            }
        }
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                int next = (j + 1) % slices;
                Vec3 a = rings[i][j], b = rings[i][next], c = rings[i + 1][next], d = rings[i + 1][j];
                faces.add(i == 0 ? List.of(a, c, d) : i == stacks - 1 ? List.of(a, b, c) : List.of(a, b, c, d));
                if (i > 0 && i % (stacks / 4) == 0) edges.add(new Edge(a, b));
                if (j % (slices / 8) == 0) edges.add(new Edge(a, d));
            }
        }
        return new RangeMesh(faces, edges);
    }
}
