package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelStorageSource.LevelStorageAccess.class)
abstract class StorageTrace {
    @Inject(method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("HEAD"))
    private void anvilpower$beginFile(CallbackInfo callback) {
        PerfTrace.FILE.begin();
    }

    @Inject(method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("RETURN"))
    private void anvilpower$endFile(CallbackInfo callback) {
        PerfTrace.FILE.end();
    }

    @Inject(
        method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtIo;writeCompressed(Lnet/minecraft/nbt/CompoundTag;Ljava/nio/file/Path;)V")
    )
    private void anvilpower$beginWrite(CallbackInfo callback) {
        PerfTrace.WRITE.begin();
    }

    @Inject(
        method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtIo;writeCompressed(Lnet/minecraft/nbt/CompoundTag;Ljava/nio/file/Path;)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endWrite(CallbackInfo callback) {
        PerfTrace.WRITE.end();
    }

    @Inject(
        method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Util;safeReplaceFile(Ljava/nio/file/Path;Ljava/nio/file/Path;Ljava/nio/file/Path;)V")
    )
    private void anvilpower$beginReplace(CallbackInfo callback) {
        PerfTrace.REPLACE.begin();
    }

    @Inject(
        method = "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Util;safeReplaceFile(Ljava/nio/file/Path;Ljava/nio/file/Path;Ljava/nio/file/Path;)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endReplace(CallbackInfo callback) {
        PerfTrace.REPLACE.end();
    }
}
