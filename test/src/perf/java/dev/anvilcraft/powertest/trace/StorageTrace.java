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
}
