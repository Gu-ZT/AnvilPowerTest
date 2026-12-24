package dev.anvilcraft.powertest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.PowerDrone;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// 移动电源、移动中继和移动连线中继沿用各自对应的方块模型。
public final class PowerDroneRenderer extends EntityRenderer<PowerDrone, PowerDroneRenderState> {
    private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
    private final BlockModelResolver models;

    /// 创建无人机实体渲染器并缓存方块模型解析器。
    ///
    /// @param context 实体渲染器上下文
    public PowerDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.models = context.getBlockModelResolver();
    }

    @Override
    public PowerDroneRenderState createRenderState() {
        return new PowerDroneRenderState();
    }

    @Override
    public void extractRenderState(PowerDrone drone, PowerDroneRenderState state, float partialTick) {
        super.extractRenderState(drone, state, partialTick);
        BlockState core = coreState(drone).setValue(BlockStateProperties.LIT, drone.view().lit());
        if (!core.equals(state.renderedState)) {
            this.models.update(state.core, core, DISPLAY);
            state.renderedState = core;
        }
    }

    private static BlockState coreState(PowerDrone drone) {
        if (drone.isLinkRelay()) {
            return AnvilPowerTest.LINK_RELAY.getDefaultState();
        }
        if (drone.isRelay()) {
            return AnvilPowerTest.RELAY.getDefaultState();
        }
        return AnvilPowerTest.GENERATOR.getDefaultState();
    }

    @Override
    public void submit(PowerDroneRenderState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poses, collector, camera);
        poses.pushPose();
        poses.scale(0.6f, 0.6f, 0.6f);
        poses.translate(-0.5f, 0, -0.5f);
        state.core.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poses.popPose();
    }
}
