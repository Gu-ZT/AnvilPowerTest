package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/// 由 [PowerNetwork#batch] 提供的短期写入器。期间的读取仍返回提交前的快照，不得跨回调复用。
public final class PowerBatch {
    private final PowerNetwork network;
    final Map<PowerPort, PendingPort> changes = new LinkedHashMap<>();

    PowerBatch(PowerNetwork network) {
        this.network = network;
    }

    /// 预留一个端口。提交前端口未接入，事务中止或同批撤销时保持断开。
    ///
    /// @param range 碰撞、传电和供电共用的范围
    /// @param power 初始功率
    /// @param listener 提交后的快照监听器
    /// @return 可继续在本批次修改的新端口
    public PowerPort connect(PowerRange range, Power power, PowerNetworkListener listener) {
        return this.connect(PowerRanges.shared(range), power, listener);
    }

    /// 预留具有独立传电和供电范围的端口。
    ///
    /// @param ranges 初始范围配置
    /// @param power 初始功率
    /// @param listener 快照和受电覆盖监听器
    /// @return 本批次内可继续修改的端口
    public PowerPort connect(PowerRanges ranges, Power power, PowerNetworkListener listener) {
        this.checkActive();
        PowerPort port = this.network.create(ranges, power, listener);
        this.changes.put(port, new PendingPort(port));
        return port;
    }

    /// 平移本批次中最新的范围，保留申报。
    ///
    /// @param port 本网络的端口
    /// @param center 最终中心位置
    public void moveTo(PowerPort port, Vec3 center) {
        PendingPort pending = this.pending(port);
        pending.ranges = pending.ranges.at(center);
    }

    /// 修改申报，不撤销本批次前面的移动。
    ///
    /// @param port 本网络的端口
    /// @param power 最终申报
    public void setPower(PowerPort port, Power power) {
        this.pending(port).power = Objects.requireNonNull(power);
    }

    /// 同时修改范围和功率。
    ///
    /// @param port 本网络的端口
    /// @param range 碰撞、传电和供电共用的范围
    /// @param power 最终申报
    public void update(PowerPort port, PowerRange range, Power power) {
        this.update(port, PowerRanges.shared(range), power);
    }

    /// 替换碰撞体积、传电范围、供电范围和功率申报。
    ///
    /// @param port 本网络的端口
    /// @param ranges 最终范围配置
    /// @param power 最终申报
    public void update(PowerPort port, PowerRanges ranges, Power power) {
        Objects.requireNonNull(ranges);
        Objects.requireNonNull(power);
        PendingPort pending = this.pending(port);
        pending.ranges = ranges;
        pending.power = power;
    }

    /// 断开端口。允许重复断开，不允许再写入该端口。
    ///
    /// @param port 本网络的端口
    public void disconnect(PowerPort port) {
        this.checkActive();
        if (!port.ownedBy(this.network)) {
            throw new IllegalArgumentException("端口不属于此网络");
        }
        if (port.grid() != PowerGrid.DETACHED || this.changes.containsKey(port)) {
            this.changes.computeIfAbsent(port, PendingPort::new).closing = true;
        }
    }

    private PendingPort pending(PowerPort port) {
        this.checkActive();
        if (!port.ownedBy(this.network)) {
            throw new IllegalArgumentException("端口不属于此网络");
        }
        PendingPort value = this.changes.get(port);
        if (value == null && port.grid() != PowerGrid.DETACHED) {
            value = new PendingPort(port);
            this.changes.put(port, value);
        }
        if (value == null || value.closing) {
            throw new IllegalStateException("端口已关闭");
        }
        return value;
    }

    private void checkActive() {
        if (this.network.active != this) {
            throw new IllegalStateException("批次已经结束");
        }
    }
}
