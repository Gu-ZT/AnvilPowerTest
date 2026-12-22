package dev.anvilcraft.powertest.client;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/// 无人机在本帧使用的方块模型和原版实体渲染状态。
public final class PowerDroneRenderState extends EntityRenderState {
    final BlockModelRenderState core = new BlockModelRenderState();
}
