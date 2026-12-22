package dev.anvilcraft.powertest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.anvilcraft.powertest.LevelFileQueue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

@Mixin(MinecraftServer.class)
abstract class ServerSaveMixin {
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
