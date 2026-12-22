package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.anvilcraft.powertest.DeviceUnloads;
import dev.anvilcraft.powertest.SurveyBudget;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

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

    @Shadow
    @Final
    private ServerLevel level;

    @ModifyArg(
        method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;processUnloads(Ljava/util/function/BooleanSupplier;)V")
    )
    private BooleanSupplier anvilpower$survey(BooleanSupplier available) {
        return SurveyBudget.wrap(this.level, available);
    }

    @ModifyExpressionValue(method = "processUnloads", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I"))
    private int anvilpower$backlog(int original, BooleanSupplier available) {
        if (available instanceof SurveyBudget budget) {
            return budget.minimum(original);
        }
        return original;
    }

    @WrapMethod(method = "processUnloads")
    private void anvilpower$drain(BooleanSupplier haveTime, Operation<Void> original) {
        if (this.toDrop.isEmpty() && this.unloadQueue.isEmpty()) {
            original.call(haveTime);
            return;
        }
        DeviceUnloads.drain(() -> original.call(haveTime));
    }
}
