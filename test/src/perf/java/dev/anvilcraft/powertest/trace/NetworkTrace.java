package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.powertest.PerfTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PowerNetwork.class)
abstract class NetworkTrace {
    @Inject(method = "commit", at = @At("HEAD"))
    private void anvilpower$beginCommit(CallbackInfo callback) {
        PerfTrace.COMMIT.begin();
    }

    @Inject(method = "commit", at = @At("RETURN"))
    private void anvilpower$endCommit(CallbackInfo callback) {
        PerfTrace.COMMIT.end();
    }

    @Inject(method = "rebuild", at = @At("HEAD"))
    private void anvilpower$beginRebuild(CallbackInfo callback) {
        PerfTrace.REBUILD.begin();
    }

    @Inject(method = "rebuild", at = @At("RETURN"))
    private void anvilpower$endRebuild(CallbackInfo callback) {
        PerfTrace.REBUILD.end();
    }

    @Inject(
        method = "batch",
        at = @At(value = "INVOKE",
            target = "Ldev/anvilcraft/power/PowerNetwork;dispatch()V")
    )
    private void anvilpower$beginDispatch(CallbackInfo callback) {
        PerfTrace.DISPATCH.begin();
    }

    @Inject(
        method = "batch",
        at = @At(value = "INVOKE",
            target = "Ldev/anvilcraft/power/PowerNetwork;dispatch()V",
            shift = At.Shift.AFTER)
    )
    private void anvilpower$endDispatch(CallbackInfo callback) {
        PerfTrace.DISPATCH.end();
    }
}
