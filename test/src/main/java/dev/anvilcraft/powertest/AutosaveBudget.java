package dev.anvilcraft.powertest;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

/// 单人实验世界可用上一刻剩余的空闲时间提前开始自动存档所在刻。只影响一次等待，不改变游戏时钟。
public final class AutosaveBudget {
    private static final long NORMAL_TICK = 50_000_000L;
    private static final long MIN_WAIT = 1_000_000L;
    private static final long MAX_LEAD = 44_000_000L;

    private AutosaveBudget() {}

    /// 计算本次自动存档刻可提前借用的纳秒时间，未开启或条件不满足时返回 `0`。
    ///
    /// @param server 当前服务端实例
    /// @param deadline 下一刻计划开始的纳秒时间戳
    /// @return 可提前借用的纳秒数
    public static long lead(MinecraftServer server, long deadline) {
        if (!Boolean.getBoolean("anvilpowertest.reserve") || server.isDedicatedServer() || !server.isSingleplayer()
            || server.isPublished() || server.getPlayerCount() != 1 || server.isPaused()) {
            return 0;
        }
        var rate = server.tickRateManager();
        if (rate.isFrozen() || rate.isSprinting() || rate.nanosecondsPerTick() != NORMAL_TICK) {
            return 0;
        }
        return available(deadline - Util.getNanos());
    }

    static long available(long remaining) {
        if (remaining <= MIN_WAIT || remaining > NORMAL_TICK) {
            return 0;
        }
        return Math.min(MAX_LEAD, remaining - MIN_WAIT);
    }
}
