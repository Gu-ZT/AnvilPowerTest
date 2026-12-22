package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PerfTrace;
import dev.anvilcraft.powertest.RangeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RangeSource.class)
interface ViewTrace {
    @Inject(method = "publish", at = @At("HEAD"))
    private void anvilpower$beginView(CallbackInfo callback) {
        PerfTrace.VIEW.begin();
    }

    @Inject(method = "publish", at = @At("RETURN"))
    private void anvilpower$endView(CallbackInfo callback) {
        PerfTrace.VIEW.end();
    }
}
