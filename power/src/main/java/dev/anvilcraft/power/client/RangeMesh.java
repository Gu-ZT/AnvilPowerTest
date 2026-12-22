package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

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

    // 获取下一绘制层会结束当前缓冲区，必须等所有面写完再取边框的缓冲区。
    static void drawCentered(
        PoseStack poses, PowerRange range, int rgb, long gameTime, float partialTick,
        VertexConsumer faces, Supplier<VertexConsumer> border
    ) {
        poses.pushPose();
        try {
            float phase = (gameTime % 40 + partialTick) / 40f;
            switch (range) {
                case OrientedBox box -> {
                    poses.mulPose(new Quaternionf(box.rotation()));
                    BOX.draw(poses.last(), box.halfSize(), rgb, phase, faces, border);
                }
                case Sphere sphere -> {
                    double r = sphere.radius();
                    SPHERE.draw(poses.last(), new Vec3(r, r, r), rgb, phase, faces, border);
                }
            }
        } finally {
            poses.popPose();
        }
    }

    private void draw(
        PoseStack.Pose pose, Vec3 size, int rgb, float phase, VertexConsumer surface, Supplier<VertexConsumer> border
    ) {
        for (Vec3 vertex : faces) {
            float x = (float) (vertex.x * size.x);
            float y = (float) (vertex.y * size.y);
            float z = (float) (vertex.z * size.z);
            // 同一个局部投影贯穿六个面或整颗球，条纹在棱、经度接缝与两极处连续。
            float u = (x + y + z) * 0.65f - phase;
            surface.addVertex(pose, x, y, z).setUv(u, 0.5f).setColor(0xFF000000 | rgb);
        }
        VertexConsumer lines = border.get();
        for (RangeMesh.Edge edge : edges) {
            lineVertex(lines, pose, edge.start(), edge.direction(), size, rgb);
            lineVertex(lines, pose, edge.end(), edge.direction(), size, rgb);
        }
    }

    private static void lineVertex(VertexConsumer lines, PoseStack.Pose pose, Vec3 v, Vec3 direction, Vec3 size, int rgb) {
        lines.addVertex(pose, (float) (v.x * size.x), (float) (v.y * size.y), (float) (v.z * size.z))
            .setColor(0xD0000000 | (rgb & 0xFFFFFF))
            .setNormal(pose, (float) direction.x, (float) direction.y, (float) direction.z);
    }
}
