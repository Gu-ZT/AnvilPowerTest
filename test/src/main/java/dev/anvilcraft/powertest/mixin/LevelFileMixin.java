package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.anvilcraft.powertest.LevelFileQueue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelStorageSource.LevelStorageAccess.class)
abstract class LevelFileMixin {
    @Unique
    private volatile @Nullable LevelFileQueue anvilpower$writes;

    @WrapOperation(
        method = "saveDataTag(Lnet/minecraft/world/level/storage/WorldData;Ljava/util/UUID;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
            + "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V")
    )
    private void anvilpower$queue(LevelStorageSource.LevelStorageAccess storage, CompoundTag data, Operation<Void> original) {
        if (LevelFileQueue.capturing(storage)) {
            if (this.anvilpower$writes == null) {
                this.anvilpower$writes = new LevelFileQueue(Util.ioPool());
            }
            if (this.anvilpower$writes.submit(storage.getLevelDirectory(), data)) {
                return;
            }
        }
        original.call(storage, data);
    }

    @Inject(method = {"checkLock", "close", "saveLevelData(Lnet/minecraft/nbt/CompoundTag;)V"}, at = @At("HEAD"))
    private void anvilpower$beforeAccess(CallbackInfo callback) {
        if (this.anvilpower$writes != null) {
            this.anvilpower$writes.await();
        }
    }

    @Inject(method = {"hasWorldData", "getDataFile", "restoreLevelDataFromOld"}, at = @At("HEAD"))
    private void anvilpower$beforeRead(CallbackInfoReturnable<?> callback) {
        if (this.anvilpower$writes != null) {
            this.anvilpower$writes.await();
        }
    }
}
