package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.anvilcraft.powertest.AutosaveBudget;
import dev.anvilcraft.powertest.LevelFileQueue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

@Mixin(MinecraftServer.class)
abstract class ServerSaveMixin {
    @Shadow
    private int ticksUntilAutosave;
    @Shadow
    protected long nextTickTimeNanos;
    @Shadow
    private long delayedTasksMaxNextTickTimeNanos;

    @WrapOperation(method = "runServer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;waitUntilNextTick()V"))
    private void anvilpower$reserve(MinecraftServer server, Operation<Void> wait) {
        if (this.ticksUntilAutosave != 1) {
            wait.call(server);
            return;
        }
        long deadline = this.nextTickTimeNanos;
        long lead = AutosaveBudget.lead(server, deadline);
        if (lead == 0) {
            wait.call(server);
            return;
        }
        // 保留引擎的任务泵和等待逻辑。仅缩短当前等待的预算；下一轮仍从原定时间推进，绝不累计偏移。
        long delayed = this.delayedTasksMaxNextTickTimeNanos;
        try {
            this.nextTickTimeNanos = deadline - lead;
            this.delayedTasksMaxNextTickTimeNanos = delayed - lead;
            wait.call(server);
        } finally {
            this.nextTickTimeNanos = deadline;
            this.delayedTasksMaxNextTickTimeNanos = delayed;
        }
    }

    @WrapOperation(
        method = "saveAllChunks",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
            + "saveDataTag(Lnet/minecraft/world/level/storage/WorldData;Ljava/util/UUID;)V")
    )
    private void anvilpower$snapshot(
        LevelStorageSource.LevelStorageAccess storage, WorldData data, @Nullable UUID id, Operation<Void> original,
        boolean silent, boolean flush, boolean force
    ) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        if (silent && !flush && !force && !server.isDedicatedServer() && Boolean.getBoolean("anvilpowertest.snapshots")) {
            LevelFileQueue.capture(storage, () -> original.call(storage, data, id));
        } else {
            original.call(storage, data, id);
        }
    }
}
