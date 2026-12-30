package dev.anvilcraft.powertest;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetworkListener;
import dev.anvilcraft.power.PowerPort;
import dev.anvilcraft.power.PowerRanges;
import dev.anvilcraft.power.Sphere;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/// 移动电源、普通中继和连线中继共用运动和生命周期，实体类型决定功率与连线能力。
public final class PowerDrone extends Entity implements RangeSource {
    private static final int PERIOD = 160;
    static double radius = 2.5;
    static double amplitude = 4;
    static BiConsumer<PowerPort, Vec3> movement = PowerPort::moveTo;
    private final long sourceId = AnvilPowerTest.SOURCE_IDS.incrementAndGet();
    private @Nullable PowerPort port;
    private int phase;
    private boolean paused;
    private boolean suspended;

    PowerDrone(EntityType<? extends PowerDrone> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    void seedPhase(int value) {
        this.phase = Math.floorMod(value, PERIOD);
    }

    /// 判断当前移动实体是否为中继器类型（含普通移动中继与移动连线中继）。
    ///
    /// @return 为中继器实体时返回 `true`
    public boolean isRelay() {
        return AnvilPowerTest.RELAY_DRONE.is(this) || this.isLinkRelay();
    }

    @Override
    public long sourceId() {
        return this.sourceId;
    }

    @Override
    public boolean isLinkRelay() {
        return AnvilPowerTest.LINK_RELAY_DRONE.is(this);
    }

    @Override
    public Sphere displayRange(float partialTick) {
        return new Sphere(this.getInterpolatedBoundingBox(partialTick).getCenter(), radius);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        this.suspended = false;
        this.attach();
    }

    void attach() {
        if (this.level() instanceof ServerLevel server && this.port == null) {
            var bounds = this.makeBoundingBox();
            var size = new Vec3(bounds.getXsize(), bounds.getYsize(), bounds.getZsize());
            var body = new OrientedBox(bounds.getCenter(), size.scale(0.5), new Quaterniond());
            Sphere range = new Sphere(body.center(), radius);
            Power power = this.isRelay() ? Power.IDLE : new Power(8, 0);
            var listener = PowerNetworkListener.display((source, before, after) -> {
                if (after.size() > 0) {
                    this.publish(after, after.generation() > 0 && after.working(), 0);
                }
            });
            AnvilPowerTest.wiring.accept(1, () -> this.port = server.getData(AnvilPowerTest.NETWORK)
                .connect(new PowerRanges(body, range, range), power, listener));
        } else if (this.level().isClientSide()) {
            this.level().getData(AnvilPowerTest.SOURCES).add(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        // 区块先变为 HIDDEN，真正写入实体存储时才会设置 UNLOADED_TO_CHUNK。
        this.suspended = this.level() instanceof ServerLevel && this.getRemovalReason() == null;
        this.detach(this.suspended || this.getRemovalReason() == RemovalReason.UNLOADED_TO_CHUNK);
        super.onRemovedFromLevel();
    }

    /// 区块在存盘移除前又变为可见时，引擎会复用原实体，不会再次触发 onAddedToLevel。
    public void resumeTracking() {
        if (this.suspended && !this.isRemoved()) {
            // setPosRaw 更新跟踪时实体坐标已更新，但旧包围盒尚未替换，attach 必须从当前坐标构造。
            this.onAddedToLevel();
        }
    }

    void detach() {
        this.detach(false);
    }

    private void detach(boolean unloading) {
        if (this.port != null) {
            DeviceUnloads.close(this.level(), this.port, unloading);
            this.port = null;
        }
        if (this.level().isClientSide()) {
            this.level().getData(AnvilPowerTest.SOURCES).remove(this);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel && !this.paused) {
            double previous = this.offset();
            this.phase = (this.phase + 1) % PERIOD;
            this.setPos(this.getX() + this.offset() - previous, this.getY(), this.getZ());
        }
    }

    @Override
    public void setPos(double x, double y, double z) {
        super.setPos(x, y, z);
        if (this.port != null) {
            movement.accept(this.port, this.getBoundingBox().getCenter());
        }
    }

    private double offset() {
        return amplitude * Math.sin(2 * Math.PI * this.phase / PERIOD);
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        if (this.port != null) {
            if (player.isShiftKeyDown()) {
                this.discard();
            } else {
                this.paused = !this.paused;
                GridMeter.send(player, this.port);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        this.phase = Math.floorMod(input.getIntOr("Phase", 0), PERIOD);
        this.paused = input.getBooleanOr("Paused", false);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("Phase", this.phase);
        output.putBoolean("Paused", this.paused);
    }
}
