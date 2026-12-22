package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anvilcraft.power.LineSegment;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

/// 由 [PowerRangeRenderer] 提取的单帧电网显示快照。后续帧的拆网、移动或缺电不会修改此帧。
public final class PowerRangeFrame {
    private static final Identifier STRIPE = Identifier.fromNamespaceAndPath("anvilpower", "textures/misc/range_stripe.png");
    private static final int FILL_ALPHA = 0x20;
    private static final int STRIPE_ALPHA = 0x58;
    private static final int BORDER_ALPHA = 0xD0;
    private static final int LINK_ALPHA = 0xF8;
    private final List<GridRenderState> grids;
    final List<SurfaceBatch> surfaces;
    final double phase;
    private final long linkAge;

    PowerRangeFrame(List<GridRenderState> grids, double phase) {
        this(grids, phase, List.of(), 0);
    }

    PowerRangeFrame(List<GridRenderState> grids, double phase, List<SurfaceBatch> surfaces, long age) {
        this.linkAge = age;
        this.surfaces = List.copyOf(surfaces);
        this.grids = List.copyOf(grids);
        this.phase = phase;
    }

    /// 获取本帧通过精确范围检测的中继线段总数，不含外壳边框。
    ///
    /// @return 实际提交的连线条数
    public int linkCount() {
        int count = 0;
        for (var grid : this.grids) {
            count += grid.links().size();
        }
        return count;
    }

    /// 计算本帧仍在更新的中继剖分使用的最旧快照年龄。静态或尚无连线时为零。
    ///
    /// @return 滞后游戏刻数，端点位置仍使用本帧插值
    public long linkAge() {
        return this.linkAge;
    }

    /// 依次提交半透明底面、运动条纹、边框与中继连线。空帧不提交绘制指令。
    ///
    /// @param poses 当前渲染阶段的姿态栈，不需要额外平移到相机位置
    /// @param collector 接收自定义几何的提交器
    /// @param camera 本帧相机的世界坐标
    public void submit(PoseStack poses, SubmitNodeCollector collector, Vec3 camera) {
        if (this.grids.isEmpty()) {
            return;
        }
        if (this.grids.getFirst().mesh() != RangeMesh.EMPTY) {
            collector.submitCustomGeometry(poses, RenderTypes.debugQuads(),
                (pose, buffer) -> this.drawFill(pose, buffer, camera));
            collector.submitCustomGeometry(poses, RenderTypes.entityTranslucentEmissive(STRIPE),
                (pose, buffer) -> this.drawStripes(pose, buffer, camera));
        }
        collector.submitCustomGeometry(poses, RenderTypes.linesTranslucentNoDepthWrite(),
            (pose, buffer) -> this.drawLines(pose, buffer, camera));
    }

    void drawFill(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
        for (GridRenderState grid : this.grids) {
            int color = ARGB.color(FILL_ALPHA, grid.rgb());
            emitQuads(grid.mesh(), point -> vertex(buffer, pose, point, camera, color));
        }
    }

    void drawStripes(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
        // 只减去相机附近的整数个周期，远离原点仍有浮点精度，移动相机不会拖动条纹。
        double offset = Math.floor(project(camera)) + this.phase;
        for (GridRenderState grid : this.grids) {
            int color = ARGB.color(STRIPE_ALPHA, grid.stripeRgb());
            emitQuads(grid.mesh(), point -> vertex(buffer, pose, point, camera, color)
                .setUv((float) (project(point) - offset), 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setUv2(240, 240)
                .setNormal(0, 1, 0));
        }
    }

    void drawLines(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
        for (GridRenderState grid : this.grids) {
            drawEdges(pose, buffer, camera, grid.mesh().edges(), ARGB.color(BORDER_ALPHA, grid.rgb()), 1.8f);
            // 中心连线在外壳内部，不参与相交面和边框的裁剪，也不随缺电变红。
            drawEdges(pose, buffer, camera, grid.links(), ARGB.color(LINK_ALPHA, grid.rgb()), 3.5f);
        }
    }

    private static double project(Vec3 point) {
        return (point.x + point.y + point.z) * 0.65;
    }

    private static void emitQuads(RangeMesh mesh, Consumer<Vec3> vertex) {
        for (List<Vec3> polygon : mesh.faces()) {
            // 两个相邻扇形三角形合为一张四边形，奇数剩余的三角形重复末顶点。
            for (int i = 1; i + 1 < polygon.size(); i += 2) {
                vertex.accept(polygon.getFirst());
                vertex.accept(polygon.get(i));
                vertex.accept(polygon.get(i + 1));
                vertex.accept(polygon.get(Math.min(i + 2, polygon.size() - 1)));
            }
        }
    }

    private static VertexConsumer vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 point, Vec3 camera, int color) {
        return buffer.addVertex(pose, (float) (point.x - camera.x), (float) (point.y - camera.y), (float) (point.z - camera.z))
            .setColor(color);
    }

    private static void drawEdges(
        PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera, List<LineSegment> edges, int color, float width
    ) {
        if (edges instanceof ProjectedLinks projection) {
            for (int i = 0; i < projection.size(); i++) {
                drawEdge(pose, buffer, camera, projection.start(i), projection.end(i), color, width);
            }
        } else {
            for (LineSegment edge : edges) {
                drawEdge(pose, buffer, camera, edge.start(), edge.end(), color, width);
            }
        }
    }

    private static void drawEdge(
        PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera, Vec3 start, Vec3 end, int color, float width
    ) {
        double x = end.x - start.x;
        double y = end.y - start.y;
        double z = end.z - start.z;
        double length = Math.sqrt(x * x + y * y + z * z);
        double scale = 0;
        if (length > 0) {
            scale = 1 / length;
        }
        float nx = (float) (x * scale);
        float ny = (float) (y * scale);
        float nz = (float) (z * scale);
        vertex(buffer, pose, start, camera, color).setNormal(pose, nx, ny, nz).setLineWidth(width);
        vertex(buffer, pose, end, camera, color).setNormal(pose, nx, ny, nz).setLineWidth(width);
    }
}
