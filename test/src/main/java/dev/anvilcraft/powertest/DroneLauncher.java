package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.registrum.util.entry.EntityEntry;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

final class DroneLauncher extends Item {
    private final EntityEntry<PowerDrone> type;

    DroneLauncher(Properties properties, EntityEntry<PowerDrone> type) {
        super(properties.stacksTo(1));
        this.type = type;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        if (!level.isClientSide()) {
            PowerDrone drone = new PowerDrone(this.type.get(), level);
            Vec3 center = Vec3.atCenterOf(context.getClickedPos().relative(context.getClickedFace()));
            drone.setPos(center.add(0, -drone.getBbHeight() / 2, 0));
            if (!level.addFreshEntity(drone)) {
                return InteractionResult.FAIL;
            }
        }
        return InteractionResult.SUCCESS;
    }
}
