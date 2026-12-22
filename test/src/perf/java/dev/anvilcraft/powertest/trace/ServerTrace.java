package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
abstract class ServerTrace {

    @Inject(method = "waitUntilNextTick", at = @At("HEAD"))
    private void anvilpower$beginBetween(CallbackInfo callback) {
        PerfTrace.BETWEEN.begin();
    }

    @Inject(method = "waitUntilNextTick", at = @At("RETURN"))
    private void anvilpower$endBetween(CallbackInfo callback) {
        PerfTrace.BETWEEN.end();
    }

    @Inject(method = "waitForTasks", at = @At("HEAD"))
    private void anvilpower$beginPark(CallbackInfo callback) {
        PerfTrace.PARK.begin();
    }

    @Inject(method = "waitForTasks", at = @At("RETURN"))
    private void anvilpower$endPark(CallbackInfo callback) {
        PerfTrace.PARK.end();
    }

    @Inject(method = "saveEverything", at = @At("HEAD"))
    private void anvilpower$beginSave(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.SAVE.begin();
    }

    @Inject(method = "saveEverything", at = @At("RETURN"))
    private void anvilpower$endSave(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.SAVE.end();
    }

    @Inject(
        method = "saveEverything",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;saveAll()V")
    )
    private void anvilpower$beginPlayers(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.PLAYERS.begin();
    }

    @Inject(
        method = "saveEverything",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;saveAll()V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endPlayers(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.PLAYERS.end();
    }

    @Inject(
        method = "saveAllChunks",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
                + "saveDataTag(Lnet/minecraft/world/level/storage/WorldData;Ljava/util/UUID;)V")
    )
    private void anvilpower$beginMetadata(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.METADATA.begin();
    }

    @Inject(
        method = "saveAllChunks",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
                + "saveDataTag(Lnet/minecraft/world/level/storage/WorldData;Ljava/util/UUID;)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endMetadata(CallbackInfoReturnable<Boolean> callback) {
        PerfTrace.METADATA.end();
    }

    @Inject(method = "tickConnection", at = @At("HEAD"))
    private void anvilpower$beginConnection(CallbackInfo callback) {
        PerfTrace.CONNECTION.begin();
    }

    @Inject(method = "tickConnection", at = @At("RETURN"))
    private void anvilpower$endConnection(CallbackInfo callback) {
        PerfTrace.CONNECTION.end();
    }

    @Inject(
        method = "tickChildren",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/PlayerChunkSender;sendNextChunks(Lnet/minecraft/server/level/ServerPlayer;)V")
    )
    private void anvilpower$beginSend(CallbackInfo callback) {
        PerfTrace.SEND.begin();
    }

    @Inject(
        method = "tickChildren",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/PlayerChunkSender;sendNextChunks(Lnet/minecraft/server/level/ServerPlayer;)V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endSend(CallbackInfo callback) {
        PerfTrace.SEND.end();
    }
}
