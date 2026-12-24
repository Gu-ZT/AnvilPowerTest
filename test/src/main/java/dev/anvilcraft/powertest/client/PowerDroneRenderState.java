package dev.anvilcraft.powertest.client;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// 无人机在本帧使用的方块模型和原版实体渲染状态。
public final class PowerDroneRenderState extends EntityRenderState {
    final BlockModelRenderState core = new BlockModelRenderState();
    @Nullable BlockState renderedState;

    /// 创建空的无人机渲染状态。
    public PowerDroneRenderState() {
    }
}
