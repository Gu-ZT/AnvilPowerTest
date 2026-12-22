package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.OptionalDouble;

/** 供方块实体与实体渲染器复用的电网范围绘制。仅在物理客户端调用。 */
public final class PowerRangeRenderer {
    private static final ResourceLocation STRIPE = ResourceLocation.fromNamespaceAndPath("anvilpower", "textures/misc/range_stripe.png");
    private static final RenderType SURFACE = RenderType.create(
        "anvilpower_surface", DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 65536, false, true,
        translucent().setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
            .setTextureState(new RenderStateShard.TextureStateShard(STRIPE, true, false))
            .createCompositeState(false)
    );
    private static final RenderType BORDER = RenderType.create(
        "anvilpower_border", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 16384,
        translucent().setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
            .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.of(1.8)))
            .createCompositeState(false)
    );

    private PowerRangeRenderer() {
    }

    private static RenderType.CompositeState.CompositeStateBuilder translucent() {
        return RenderType.CompositeState.builder()
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setCullState(RenderStateShard.NO_CULL);
    }

    /** 矩阵原点应位于插值后的范围中心，避免对移动实体重复应用世界坐标或摄像机偏移。 */
    public static void drawCentered(PoseStack poses, MultiBufferSource buffers, PowerRange range, int rgb, long gameTime, float partialTick) {
        poses.pushPose();
        try {
            float phase = (gameTime % 40 + partialTick) / 40f;
            switch (range) {
                case OrientedBox box -> {
                    poses.mulPose(new Quaternionf(box.rotation()));
                    draw(poses.last(), buffers, RangeMesh.BOX, box.halfSize(), rgb, phase);
                }
                case Sphere sphere -> {
                    double r = sphere.radius();
                    draw(poses.last(), buffers, RangeMesh.SPHERE, new Vec3(r, r, r), rgb, phase);
                }
            }
        } finally {
            poses.popPose();
        }
    }

    private static void draw(PoseStack.Pose pose, MultiBufferSource buffers, RangeMesh mesh, Vec3 size, int rgb, float phase) {
        VertexConsumer faces = buffers.getBuffer(SURFACE);
        for (Vec3 vertex : mesh.faces()) {
            float x = (float) (vertex.x * size.x);
            float y = (float) (vertex.y * size.y);
            float z = (float) (vertex.z * size.z);
            // 同一个局部投影贯穿六个面或整颗球，条纹在棱、经度接缝与两极处连续。
            float u = (x + y + z) * 0.65f - phase;
            faces.addVertex(pose, x, y, z).setUv(u, 0.5f).setColor(0xFF000000 | rgb);
        }
        VertexConsumer lines = buffers.getBuffer(BORDER);
        for (RangeMesh.Edge edge : mesh.edges()) {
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
