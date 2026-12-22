package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.anvilcraft.power.PowerRange;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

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
    public static void drawCentered(
        PoseStack poses, MultiBufferSource buffers, PowerRange range, int rgb, long gameTime, float partialTick
    ) {
        RangeMesh.drawCentered(poses, range, rgb, gameTime, partialTick, buffers.getBuffer(SURFACE), () -> buffers.getBuffer(BORDER));
    }
}
