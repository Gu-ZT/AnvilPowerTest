package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class PlayerTrace {
    @Inject(method = "doTick", at = @At("HEAD"))
    private void anvilpower$beginPlayer(CallbackInfo callback) {
        PerfTrace.PLAYER.begin();
    }

    @Inject(method = "doTick", at = @At("RETURN"))
    private void anvilpower$endPlayer(CallbackInfo callback) {
        PerfTrace.PLAYER.end();
    }
}
