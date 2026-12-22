package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.anvilcraft.powertest.DeviceUnloads;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Queue;
import java.util.function.BooleanSupplier;

@Mixin(ChunkMap.class)
abstract class BlockUnloadMixin {
    @Shadow
    @Final
    private LongSet toDrop;
    @Shadow
    @Final
    private Queue<Runnable> unloadQueue;

    @WrapMethod(method = "processUnloads")
    private void anvilpower$drain(BooleanSupplier haveTime, Operation<Void> original) {
        if (this.toDrop.isEmpty() && this.unloadQueue.isEmpty()) {
            original.call(haveTime);
            return;
        }
        DeviceUnloads.drain(() -> original.call(haveTime));
    }
}
