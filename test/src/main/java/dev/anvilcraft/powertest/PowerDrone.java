package dev.anvilcraft.powertest;

import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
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
import org.jspecify.annotations.Nullable;

/** 移动电源与移动中继共用运动和生命周期；实体类型决定功率，存取档后也不会互换。 */
public final class PowerDrone extends Entity implements RangeSource {
    private static final int PERIOD = 160;
    private static final double RADIUS = 2.5;
    private @Nullable PowerNetwork.Port port;
    private int phase;
    private boolean paused;

    PowerDrone(EntityType<? extends PowerDrone> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public boolean isRelay() {
        return AnvilPowerTest.RELAY_DRONE.is(this);
    }

    @Override
    public Sphere displayRange(float partialTick) {
        return new Sphere(getInterpolatedBoundingBox(partialTick).getCenter(), RADIUS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level() instanceof ServerLevel server && port == null) {
            Sphere range = new Sphere(getBoundingBox().getCenter(), RADIUS);
            Power power = isRelay() ? Power.IDLE : new Power(8, 0);
            port = server.getData(AnvilPowerTest.NETWORK).connect(range, power, (source, before, after) -> {
                if (after.size() > 0) {
                    publish(after, after.generation() > 0 && after.working(), 0);
                }
            });
        } else if (level().isClientSide()) {
            level().getData(AnvilPowerTest.SOURCES).add(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        if (port != null) {
            port.close();
            port = null;
        }
        if (level().isClientSide()) {
            level().getData(AnvilPowerTest.SOURCES).remove(this);
        }
        super.onRemovedFromLevel();
    }

    @Override
    public void tick() {
        super.tick();
        if (port != null && !paused) {
            double previous = offset();
            phase = (phase + 1) % PERIOD;
            setPos(getX() + offset() - previous, getY(), getZ());
        }
    }

    @Override
    public void setPos(double x, double y, double z) {
        super.setPos(x, y, z);
        if (port != null) {
            port.moveTo(getBoundingBox().getCenter());
        }
    }

    private double offset() {
        return 4 * Math.sin(2 * Math.PI * phase / PERIOD);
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
        if (port != null) {
            if (player.isShiftKeyDown()) {
                discard();
            } else {
                paused = !paused;
                GridMeter.send(player, port.state());
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        phase = Math.floorMod(input.getIntOr("Phase", 0), PERIOD);
        paused = input.getBooleanOr("Paused", false);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("Phase", phase);
        output.putBoolean("Paused", paused);
    }
}
