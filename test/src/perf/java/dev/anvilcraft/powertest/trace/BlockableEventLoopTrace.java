package dev.anvilcraft.powertest.trace;

import dev.anvilcraft.powertest.PreciseWait;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockableEventLoop.class)
abstract class BlockableEventLoopTrace {
    @Redirect(
        method = "waitForTasks",
        at = @At(value = "INVOKE", target = "Ljava/util/concurrent/locks/LockSupport;parkNanos(Ljava/lang/Object;J)V")
    )
    private void anvilpower$park(Object blocker, long waitNanos) {
        PreciseWait.park(blocker, waitNanos);
    }
}
