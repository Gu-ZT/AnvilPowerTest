package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anvilcraft.power.PowerLinkSnapshot;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/// 显式输电线直线渲染工具，复用 [PowerRangeFrame] 的无下垂笔直线段管线、透明度与线宽参数。
public final class ExplicitLinkRenderer {
    /// 与 [PowerRangeFrame] 保持一致的中继连线透明度。
    public static final int LINK_ALPHA = 0xF8;
    /// 与 [PowerRangeFrame] 保持一致的中继连线像素线宽。
    public static final float LINK_WIDTH = 3.5f;

    private ExplicitLinkRenderer() {
    }

    /// 按视锥与外扩边距筛选可见的显式输电线快照，保留两端在视锥外但线段穿越视锥的连线。
    ///
    /// @param links 待筛选的输电线快照列表
    /// @param frustum 当前帧世界空间视锥
    /// @param margin 为线宽预留的世界空间边距，必须非负且有限
    /// @return 通过视锥检测的输电线列表
    public static List<PowerLinkSnapshot> cull(List<PowerLinkSnapshot> links, Frustum frustum, double margin) {
        if (!Double.isFinite(margin) || margin < 0d) {
            throw new IllegalArgumentException("Invalid link margin");
        }
        if (links.isEmpty()) {
            return List.of();
        }
        List<PowerLinkSnapshot> visible = new ArrayList<>(links.size());
        for (PowerLinkSnapshot link : links) {
            AABB bounds = new AABB(link.startAnchor(), link.endAnchor()).inflate(margin);
            if (frustum.isVisible(bounds)) {
                visible.add(link);
            }
        }
        return List.copyOf(visible);
    }

    /// 使用 [RenderTypes#linesTranslucentNoDepthWrite()] 提交全部显式输电线笔直几何。
    ///
    /// @param poses 当前渲染阶段姿态栈
    /// @param collector 自定义几何提交器
    /// @param camera 当前帧相机世界坐标
    /// @param links 待绘制的显式输电线快照列表
    /// @param unpoweredRgb 未并网或未通电时使用的 `0xRRGGBB` 颜色
    public static void submit(
        PoseStack poses,
        SubmitNodeCollector collector,
        Vec3 camera,
        List<PowerLinkSnapshot> links,
        int unpoweredRgb
    ) {
        if (links.isEmpty()) {
            return;
        }
        collector.submitCustomGeometry(
            poses,
            RenderTypes.linesTranslucentNoDepthWrite(),
            (pose, buffer) -> drawLinks(pose, buffer, camera, links, unpoweredRgb)
        );
    }

    /// 向顶点缓冲写入全部显式输电线的单段笔直顶点。
    ///
    /// @param pose 当前变换矩阵
    /// @param buffer 线条顶点缓冲
    /// @param camera 当前帧相机世界坐标
    /// @param links 显式输电线快照列表
    /// @param unpoweredRgb 未并网或未通电时使用的 `0xRRGGBB` 颜色
    public static void drawLinks(
        PoseStack.Pose pose,
        VertexConsumer buffer,
        Vec3 camera,
        List<PowerLinkSnapshot> links,
        int unpoweredRgb
    ) {
        for (PowerLinkSnapshot link : links) {
            int rgb = link.energized() && link.gridId() != 0L
                ? PowerRangeRenderer.color(link.gridId())
                : unpoweredRgb;
            int argb = ARGB.color(LINK_ALPHA, rgb);
            drawLink(pose, buffer, camera, link.startAnchor(), link.endAnchor(), argb, LINK_WIDTH);
        }
    }

    /// 向顶点缓冲写入单条相机相对坐标直线段的两个端点与单位方向法线。
    ///
    /// @param pose 当前变换矩阵
    /// @param buffer 线条顶点缓冲
    /// @param camera 当前帧相机世界坐标
    /// @param start 起点世界坐标
    /// @param end 终点世界坐标
    /// @param argb 带透明度的 `0xAARRGGBB` 颜色
    /// @param width 线条像素宽度
    public static void drawLink(
        PoseStack.Pose pose,
        VertexConsumer buffer,
        Vec3 camera,
        Vec3 start,
        Vec3 end,
        int argb,
        float width
    ) {
        double dx = end.x - start.x;
        double dy = end.y - start.y;
        double dz = end.z - start.z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double scale = length > 0d ? 1d / length : 0d;
        float nx = (float) (dx * scale);
        float ny = (float) (dy * scale);
        float nz = (float) (dz * scale);
        buffer.addVertex(pose, (float) (start.x - camera.x), (float) (start.y - camera.y), (float) (start.z - camera.z))
            .setColor(argb)
            .setNormal(pose, nx, ny, nz)
            .setLineWidth(width);
        buffer.addVertex(pose, (float) (end.x - camera.x), (float) (end.y - camera.y), (float) (end.z - camera.z))
            .setColor(argb)
            .setNormal(pose, nx, ny, nz)
            .setLineWidth(width);
    }
}
