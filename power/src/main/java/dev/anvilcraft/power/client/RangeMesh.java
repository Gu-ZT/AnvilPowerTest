package dev.anvilcraft.power.client;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** 缓存局部空间顶点，各元件只需按尺寸缩放并改变条纹相位。 */
record RangeMesh(List<Vec3> faces, List<Edge> edges) {
    static final RangeMesh BOX = box();
    static final RangeMesh SPHERE = sphere(32, 16);

    private static RangeMesh box() {
        List<Vec3> faces = new ArrayList<>();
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
                faces.add(corners[base]);
                faces.add(corners[base | b]);
                faces.add(corners[base | b | c]);
                faces.add(corners[base | c]);
            }
            for (int base : new int[]{0, b, c, b | c}) {
                edges.add(new Edge(corners[base], corners[base | a]));
            }
        }
        return new RangeMesh(List.copyOf(faces), List.copyOf(edges));
    }

    private static RangeMesh sphere(int slices, int stacks) {
        List<Vec3> faces = new ArrayList<>();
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
                faces.add(rings[i][j]);
                faces.add(rings[i][next]);
                faces.add(rings[i + 1][next]);
                faces.add(rings[i + 1][j]);
                if (i > 0 && i % (stacks / 4) == 0) {
                    edges.add(new Edge(rings[i][j], rings[i][next]));
                }
                if (j % (slices / 8) == 0) {
                    edges.add(new Edge(rings[i][j], rings[i + 1][j]));
                }
            }
        }
        return new RangeMesh(List.copyOf(faces), List.copyOf(edges));
    }

    record Edge(Vec3 start, Vec3 end, Vec3 direction) {
        Edge(Vec3 start, Vec3 end) {
            this(start, end, end.subtract(start).normalize());
        }
    }
}
