package dev.anvilcraft.powertest;

import java.util.concurrent.locks.LockSupport;

/// 压测源集的可选高分辨率等待。普通客户端和服务器不加载此类。
public final class PreciseWait {
    private static final long PARK_SLICE = 1_000_000L;
    private static final long SPIN_TAIL = 250_000L;

    private PreciseWait() {}

    /// 在目标截止时间前以小片段休眠，并在最后一小段使用自旋，避免平台长时间过睡。
    ///
    /// @param blocker 原版等待器传入的阻塞标识
    /// @param waitNanos 原版请求的等待纳秒数
    public static void park(Object blocker, long waitNanos) {
        if (!Boolean.getBoolean("power.preciseWait") || !Thread.currentThread().getName().equals("Server thread")
            || waitNanos <= 0) {
            LockSupport.parkNanos(blocker, waitNanos);
            return;
        }
        long deadline = System.nanoTime() + waitNanos;
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return;
            }
            if (remaining > SPIN_TAIL) {
                LockSupport.parkNanos(blocker, Math.min(PARK_SLICE, remaining - SPIN_TAIL));
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
            } else {
                Thread.onSpinWait();
            }
        }
    }
}
