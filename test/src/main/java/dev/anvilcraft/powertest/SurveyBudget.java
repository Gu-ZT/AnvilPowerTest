package dev.anvilcraft.powertest;

import net.minecraft.server.level.ServerLevel;

import java.util.function.BooleanSupplier;

/// 只限制巡检跳转后普通刻中的卸载任务。强制保存和停服不经此入口，不能对它们限流。
///
/// @param available 引擎原始的空闲时间判断条件
/// @param start 本次卸载窗口开始时的纳秒时间戳
public record SurveyBudget(BooleanSupplier available, long start) implements BooleanSupplier {
    /// 在巡检后的限流窗口内包装卸载判断条件，超出窗口后直接返回原条件。
    ///
    /// @param level 服务端世界
    /// @param original 引擎原始的空闲时间判断条件
    /// @return 包装后的限流条件或原条件
    public static BooleanSupplier wrap(ServerLevel level, BooleanSupplier original) {
        Integer tick = level.getExistingDataOrNull(AnvilPowerTest.SURVEY_START);
        if (tick == null) {
            return original;
        }
        if (level.getServer().getTickCount() - tick >= 100) {
            level.removeData(AnvilPowerTest.SURVEY_START);
            return original;
        }
        return new SurveyBudget(original, System.nanoTime());
    }

    /// 保留强制消化积压的下限，队列过大时按比例追赶；不改任务顺序，不丢弃待保存区块。
    ///
    /// @param backlog 当前待卸载区块积压数
    /// @return 本刻至少应处理的卸载数量
    public int minimum(int backlog) {
        return Math.min(backlog, Math.max(64, backlog / 32));
    }

    @Override
    public boolean getAsBoolean() {
        return System.nanoTime() - this.start < 8_000_000 && this.available.getAsBoolean();
    }
}
