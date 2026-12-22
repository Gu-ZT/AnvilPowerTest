package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.anvilcraft.powertest.DeviceUnloads;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PersistentEntitySectionManager.class)
abstract class EntityUnloadMixin {
    @Shadow
    @Final
    private LongSet chunksToUnload;

    @WrapMethod(method = "processUnloads")
    private void anvilpower$drain(Operation<Void> original) {
        if (this.chunksToUnload.isEmpty()) {
            original.call();
            return;
        }
        DeviceUnloads.drain(() -> original.call());
    }
}
