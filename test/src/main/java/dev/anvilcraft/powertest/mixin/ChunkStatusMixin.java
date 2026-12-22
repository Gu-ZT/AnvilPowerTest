package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.anvilcraft.powertest.DeviceUnloads;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Set;

/// 区块降级会同步停止实体跟踪，此时尚未进入实体存储的 processUnloads。
@Mixin(DistanceManager.class)
abstract class ChunkStatusMixin {
    @Shadow
    @Final
    protected Set<ChunkHolder> chunksToUpdateFutures;

    @WrapMethod(method = "updateChunkFutures")
    private boolean anvilpower$statuses(ChunkMap scheduler, Operation<Boolean> original) {
        if (this.chunksToUpdateFutures.isEmpty()) {
            return original.call(scheduler);
        }
        return DeviceUnloads.drainChanges(() -> original.call(scheduler));
    }
}
