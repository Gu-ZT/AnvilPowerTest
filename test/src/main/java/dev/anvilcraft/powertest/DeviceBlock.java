package dev.anvilcraft.powertest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// 测试设备共用实体与交互，只有负载灯需要按游戏刻工作。
public final class DeviceBlock extends Block implements EntityBlock {
    DeviceBlock(Properties properties) {
        super(properties.strength(0.5f).lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 12 : 0));
        this.registerDefaultState(this.defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeviceBlockEntity(AnvilPowerTest.DEVICE.get(), pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || !state.is(AnvilPowerTest.LAMP) || type != AnvilPowerTest.DEVICE.get()) {
            return null;
        }
        return (world, pos, current, entity) -> ((DeviceBlockEntity) entity).tickLamp(server);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DeviceBlockEntity device) {
            if (state.is(AnvilPowerTest.GENERATOR)) {
                device.adjustGenerator(player.isShiftKeyDown());
            } else if (state.is(AnvilPowerTest.TRANSMITTER) && player.isShiftKeyDown()) {
                device.toggleSupply();
            }
            device.readMeter(player);
        }
        return InteractionResult.SUCCESS;
    }
}
