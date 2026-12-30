package dev.anvilcraft.powertest;

import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetworkListener;
import dev.anvilcraft.power.PowerPort;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.PowerRanges;
import dev.anvilcraft.power.Sphere;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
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

/// 方块坐标只在宿主内部使用。功率、拓扑和设备状态只由服务端判定。
public final class DeviceBlockEntity extends BlockEntity implements RangeSource {
    static double relayRadius = 3;
    private final long sourceId = AnvilPowerTest.SOURCE_IDS.incrementAndGet();
    private @Nullable PowerPort port;
    private int orientation;
    private boolean disabled;
    private boolean localSupply;
    private PowerRanges ranges;
    private int workTicks;

    DeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.ranges = this.createRanges();
    }

    private PowerRanges createRanges() {
        Vec3 center = Vec3.atCenterOf(this.worldPosition);
        var body = OrientedBox.cube(center, 0.5);
        if (this.getBlockState().is(AnvilPowerTest.TRANSMITTER)) {
            return new PowerRanges(body, new Sphere(center, 6), this.localSupply ? new Sphere(center, 2) : null);
        }
        if (this.getBlockState().is(AnvilPowerTest.DISTRIBUTOR)) {
            return new PowerRanges(body, null, new Sphere(center, 3));
        }
        if (this.getBlockState().is(AnvilPowerTest.GENERATOR)) {
            Quaterniond rotation = switch (this.orientation) {
                case 1 -> new Quaterniond().rotationY(Math.PI / 4);
                case 2 -> new Quaterniond().rotationY(Math.PI / 2);
                case 3 -> new Quaterniond().rotationY(-Math.PI / 4).rotateZ(Math.PI / 6);
                default -> new Quaterniond();
            };
            var box = new OrientedBox(center, new Vec3(4.5, 1.5, 1.5), rotation);
            return new PowerRanges(body, box, box);
        }
        if (this.getBlockState().is(AnvilPowerTest.RELAY) || this.isLinkRelay()) {
            var sphere = new Sphere(center, relayRadius);
            return new PowerRanges(body, sphere, sphere);
        }
        return new PowerRanges(body, null, null);
    }

    @Override
    public long sourceId() {
        return this.sourceId;
    }

    @Override
    public boolean isLinkRelay() {
        return this.getBlockState().is(AnvilPowerTest.LINK_RELAY);
    }

    @Override
    public boolean localSupply() {
        return this.localSupply;
    }

    @Override
    public PowerRanges displayRanges(float partialTick) {
        var snapshot = this.view();
        if (this.orientation != snapshot.orientation() || this.localSupply != snapshot.localSupply()) {
            this.orientation = snapshot.orientation();
            this.localSupply = snapshot.localSupply();
            this.ranges = this.createRanges();
        }
        return this.ranges;
    }

    @Override
    public PowerRange displayRange(float partialTick) {
        PowerRanges visible = this.displayRanges(partialTick);
        if (visible.transmission() != null) {
            return visible.transmission();
        }
        return visible.supply() == null ? visible.body() : visible.supply();
    }

    void readMeter(Player player) {
        if (this.port != null) {
            GridMeter.send(player, this.port);
        }
    }

    GridState grid() {
        return this.port == null ? GridState.DISCONNECTED : this.port.state();
    }

    private Power power() {
        if (this.getBlockState().is(AnvilPowerTest.LAMP)) {
            return new Power(0, 6);
        }
        if (this.getBlockState().is(AnvilPowerTest.GENERATOR) && !this.disabled) {
            return new Power(8, 0);
        }
        return Power.IDLE;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.attach();
    }

    /// 只查客户端区块缓存，不请求加载；`ClientLevel.hasChunk` 在该版本始终为 `true`。
    ///
    /// @return 方块实体仍在客户端已缓存区块内且未移除时返回 `true`
    public boolean inClientCache() {
        return !this.isRemoved() && this.level != null && this.level.isClientSide() && this.level.getChunkSource().hasChunk(
            SectionPos.blockToSectionCoord(this.worldPosition.getX()), SectionPos.blockToSectionCoord(this.worldPosition.getZ()));
    }

    void attach() {
        if (this.level instanceof ServerLevel server && this.port == null) {
            var listener = PowerNetworkListener.display((port, before, after) -> this.refreshDisplay(port, after));
            AnvilPowerTest.wiring.accept(1, () -> this.port = server.getData(AnvilPowerTest.NETWORK)
                .connect(this.ranges, this.power(), listener));
        } else if (this.level != null && this.inClientCache() && !this.getBlockState().is(AnvilPowerTest.LAMP)) {
            this.level.getData(AnvilPowerTest.SOURCES).add(this);
        }
    }

    private void refreshDisplay(PowerPort source, GridState after) {
        if (after.size() == 0 || this.isRemoved() || !(this.level instanceof ServerLevel server) || !server.isLoaded(this.worldPosition)) {
            return;
        }
        BlockState state = this.getBlockState();
        boolean lit = !this.disabled && after.generation() > 0 && after.working();
        if (state.is(AnvilPowerTest.LAMP)) {
            lit = source.powered();
        }
        if (state.getValue(BlockStateProperties.LIT) != lit) {
            server.setBlock(this.worldPosition, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
        }
        if (!state.is(AnvilPowerTest.LAMP)) {
            this.publish(after, lit, this.orientation);
        }
    }

    void toggleSupply() {
        this.localSupply = !this.localSupply;
        this.refresh();
        this.setChanged();
    }

    void adjustGenerator(boolean togglePower) {
        if (!(this.level instanceof ServerLevel)) {
            return;
        }
        if (togglePower) {
            this.disabled = !this.disabled;
        } else {
            this.orientation = (this.orientation + 1) % 4;
        }
        this.refresh();
        this.setChanged();
    }

    private void refresh() {
        this.ranges = this.createRanges();
        if (this.port != null) {
            this.port.update(this.ranges, this.power());
            // 旋转、切换局部供电或关闭并联发电机时，全网显示状态可能不变。
            this.refreshDisplay(this.port, this.port.state());
        }
    }

    void tickLamp(ServerLevel server) {
        if (this.port != null && this.port.powered() && ++this.workTicks >= 20) {
            this.workTicks = 0;
            Vec3 center = this.ranges.body().center();
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y + 0.65, center.z, 4, 0.2, 0.05, 0.2, 0.02);
        }
    }

    void detach() {
        this.detach(false);
    }

    private void detach(boolean unloading) {
        if (this.port != null) {
            DeviceUnloads.close(this.level, this.port, unloading);
            this.port = null;
        }
        if (this.level != null && this.level.isClientSide()) {
            this.level.getData(AnvilPowerTest.SOURCES).remove(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        this.detach(true);
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        this.detach();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("Orientation", this.orientation);
        output.putBoolean("Disabled", this.disabled);
        output.putBoolean("LocalSupply", this.localSupply);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.orientation = Math.floorMod(input.getIntOr("Orientation", 0), 4);
        this.disabled = input.getBooleanOr("Disabled", false);
        this.localSupply = input.getBooleanOr("LocalSupply", false);
        this.refresh();
    }
}
