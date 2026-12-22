package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerChunkCache.class)
abstract class ChunkTrace {
    @Inject(method = "tick", at = @At("HEAD"))
    private void anvilpower$beginCache(CallbackInfo callback) {
        PerfTrace.CACHE.begin();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void anvilpower$endCache(CallbackInfo callback) {
        PerfTrace.CACHE.end();
    }

    @Inject(method = "broadcastChangedChunks", at = @At("HEAD"))
    private void anvilpower$beginBroadcast(CallbackInfo callback) {
        PerfTrace.BROADCAST.begin();
    }

    @Inject(method = "broadcastChangedChunks", at = @At("RETURN"))
    private void anvilpower$endBroadcast(CallbackInfo callback) {
        PerfTrace.BROADCAST.end();
    }

    @Inject(method = "runDistanceManagerUpdates", at = @At("HEAD"))
    private void anvilpower$beginDistance(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.DISTANCE.begin();
    }

    @Inject(method = "runDistanceManagerUpdates", at = @At("RETURN"))
    private void anvilpower$endDistance(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.DISTANCE.end();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;tick(Ljava/util/function/BooleanSupplier;)V")
    )
    private void anvilpower$beginUnload(CallbackInfo callback) {
        PerfTrace.UNLOAD.begin();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;tick(Ljava/util/function/BooleanSupplier;)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endUnload(CallbackInfo callback) {
        PerfTrace.UNLOAD.end();
    }

    @Inject(
        method = {"getChunk", "getChunkFuture"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache$MainThreadExecutor;"
            + "managedBlock(Ljava/util/function/BooleanSupplier;)V")
    )
    private void anvilpower$beginWait(CallbackInfoReturnable<?> callback) {
        PerfTrace.WAIT.begin();
    }

    @Inject(
        method = {"getChunk", "getChunkFuture"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache$MainThreadExecutor;"
            + "managedBlock(Ljava/util/function/BooleanSupplier;)V", shift = At.Shift.AFTER)
    )
    private void anvilpower$endWait(CallbackInfoReturnable<?> callback) {
        PerfTrace.WAIT.end();
    }
}
