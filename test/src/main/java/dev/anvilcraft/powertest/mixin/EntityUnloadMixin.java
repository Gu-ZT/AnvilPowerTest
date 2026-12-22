package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.anvilcraft.powertest.DeviceUnloads;
import dev.anvilcraft.powertest.PowerDrone;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PersistentEntitySectionManager.class)
abstract class EntityUnloadMixin {
    @Shadow
    @Final
    private LongSet chunksToUnload;

    @Inject(method = "startTracking", at = @At("TAIL"))
    private void anvilpower$resume(EntityAccess entity, CallbackInfo callback) {
        if (entity instanceof PowerDrone drone) {
            drone.resumeTracking();
        }
    }

    @WrapMethod(method = "processUnloads")
    private void anvilpower$drain(Operation<Void> original) {
        if (this.chunksToUnload.isEmpty()) {
            original.call();
            return;
        }
        DeviceUnloads.drain(() -> original.call());
    }
}
