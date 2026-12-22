package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class LevelTrace {
    @Inject(method = "tick", at = @At("HEAD"))
    private void anvilpower$beginLevel(CallbackInfo callback) {
        PerfTrace.LEVEL.begin();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void anvilpower$endLevel(CallbackInfo callback) {
        PerfTrace.LEVEL.end();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;tick()V")
    )
    private void anvilpower$beginManager(CallbackInfo callback) {
        PerfTrace.MANAGER.begin();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;tick()V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endManager(CallbackInfo callback) {
        PerfTrace.MANAGER.end();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;sendEntityChanges()V")
    )
    private void anvilpower$beginTracking(CallbackInfo callback) {
        PerfTrace.TRACKING.begin();
    }

    @Inject(
        method = "tick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;sendEntityChanges()V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endTracking(CallbackInfo callback) {
        PerfTrace.TRACKING.end();
    }

    @Inject(
        method = "save",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerChunkCache;save(Z)V")
    )
    private void anvilpower$beginChunks(CallbackInfo callback) {
        PerfTrace.CHUNKS.begin();
    }

    @Inject(
        method = "save",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerChunkCache;save(Z)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endChunks(CallbackInfo callback) {
        PerfTrace.CHUNKS.end();
    }

    @Inject(
        method = "save",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;"
                + "autoSave()V")
    )
    private void anvilpower$beginEntities(CallbackInfo callback) {
        PerfTrace.ENTITIES.begin();
    }

    @Inject(
        method = "save",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;"
                + "autoSave()V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endEntities(CallbackInfo callback) {
        PerfTrace.ENTITIES.end();
    }
}
