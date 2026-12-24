package dev.anvilcraft.powertest;

import dev.anvilcraft.power.PowerNetwork;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/// 批量搭建工具主动拆分的世界操作。只持有尚未执行的建造指令，不跨刻保留电网事务。
public final class DevicePlacement implements Consumer<Runnable> {
    private final ArrayDeque<Runnable> remaining = new ArrayDeque<>();
    private long hostTime;

    /// 创建空的分批建造队列。
    public DevicePlacement() {
    }

    @Override
    public void accept(Runnable operation) {
        this.remaining.addLast(operation);
    }

    /// 返回队列中是否已无待执行的建造操作。
    ///
    /// @return 全部操作均已执行完成时返回 `true`
    public boolean finished() {
        return this.remaining.isEmpty();
    }

    /// 在世界线程执行一个批次，始终至少处理一项。时间预算只控制是否开始下一项，不打断当前操作或最终通知。
    ///
    /// @param network 关联的电网实例
    /// @param limit 本批次最多执行的操作数
    /// @param nanos 本批次的时间预算（纳秒）
    /// @return 本批次中执行宿主操作的时间（纳秒），不含提交和通知
    public long advance(PowerNetwork network, int limit, long nanos) {
        if (limit <= 0 || nanos <= 0) {
            throw new IllegalArgumentException("Expected a positive count and time budget");
        }
        long start = System.nanoTime();
        network.batch(batch -> {
            for (int i = 0; i < limit && !this.remaining.isEmpty(); i++) {
                this.remaining.removeFirst().run();
                if (System.nanoTime() - start >= nanos) {
                    break;
                }
            }
            this.hostTime = System.nanoTime() - start;
        });
        return this.hostTime;
    }
}
