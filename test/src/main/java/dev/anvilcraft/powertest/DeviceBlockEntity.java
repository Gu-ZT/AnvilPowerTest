package dev.anvilcraft.powertest;

import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.jspecify.annotations.Nullable;

/** 方块坐标只在宿主内部使用。功率、拓扑和设备状态只由服务端判定。 */
public final class DeviceBlockEntity extends BlockEntity implements RangeSource {
    private @Nullable PowerNetwork.Port port;
    private int orientation;
    private boolean disabled;
    private PowerRange range;
    private int workTicks;

    DeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        range = createRange();
    }

    private PowerRange createRange() {
        Vec3 center = Vec3.atCenterOf(worldPosition);
        if (getBlockState().is(AnvilPowerTest.GENERATOR)) {
            Quaterniond rotation = switch (orientation) {
                case 1 -> new Quaterniond().rotationY(Math.PI / 4);
                case 2 -> new Quaterniond().rotationY(Math.PI / 2);
                case 3 -> new Quaterniond().rotationY(-Math.PI / 4).rotateZ(Math.PI / 6);
                default -> new Quaterniond();
            };
            return new OrientedBox(center, new Vec3(4.5, 1.5, 1.5), rotation);
        }
        if (getBlockState().is(AnvilPowerTest.RELAY)) {
            return new Sphere(center, 3);
        }
        return OrientedBox.cube(center, 0.5);
    }

    @Override
    public PowerRange displayRange(float partialTick) {
        int current = view().orientation();
        if (orientation != current) {
            orientation = current;
            range = createRange();
        }
        return range;
    }

    GridState grid() {
        return port == null ? GridState.DISCONNECTED : port.state();
    }

    private Power power() {
        if (getBlockState().is(AnvilPowerTest.LAMP)) {
            return new Power(0, 6);
        }
        if (getBlockState().is(AnvilPowerTest.GENERATOR) && !disabled) {
            return new Power(8, 0);
        }
        return Power.IDLE;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && port == null) {
            port = server.getData(AnvilPowerTest.NETWORK).connect(range, power(), this::onGridChanged);
        } else if (level != null && level.isClientSide() && !getBlockState().is(AnvilPowerTest.LAMP)) {
            level.getData(AnvilPowerTest.SOURCES).add(this);
        }
    }

    private void onGridChanged(PowerNetwork.Port source, GridState before, GridState after) {
        if (after.size() == 0 || isRemoved() || !(level instanceof ServerLevel server) || !server.isLoaded(worldPosition)) {
            return;
        }
        BlockState state = getBlockState();
        boolean lit = !disabled && after.generation() > 0 && after.working();
        if (state.getValue(BlockStateProperties.LIT) != lit) {
            server.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
        }
        if (!state.is(AnvilPowerTest.LAMP)) {
            publish(after, lit, orientation);
        }
    }

    void adjustGenerator(boolean togglePower) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        if (togglePower) {
            disabled = !disabled;
        } else {
            orientation = (orientation + 1) % 4;
            range = createRange();
        }
        if (port != null) {
            port.update(range, power());
            // 旋转可能不改变拓扑或总功率，这时没有新的电网事件。
            publish(grid(), getBlockState().getValue(BlockStateProperties.LIT), orientation);
        }
        setChanged();
    }

    void tickLamp(ServerLevel server) {
        if (grid().working() && ++workTicks >= 20) {
            workTicks = 0;
            Vec3 center = range.center();
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y + 0.65, center.z, 4, 0.2, 0.05, 0.2, 0.02);
        }
    }

    private void detach() {
        if (port != null) {
            port.close();
            port = null;
        }
        if (level != null && level.isClientSide()) {
            level.getData(AnvilPowerTest.SOURCES).remove(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        detach();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        detach();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("Orientation", orientation);
        output.putBoolean("Disabled", disabled);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        orientation = Math.floorMod(input.getIntOr("Orientation", 0), 4);
        disabled = input.getBooleanOr("Disabled", false);
        range = createRange();
        if (port != null) {
            port.update(range, power());
            publish(grid(), getBlockState().getValue(BlockStateProperties.LIT), orientation);
        }
    }
}
