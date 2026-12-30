package dev.anvilcraft.power;

/// 每个端口只保留最终的范围和申报；不同端口按首次写入顺序提交。
final class PendingPort {
    PowerRanges ranges;
    Power power;
    boolean closing;

    PendingPort(PowerPort port) {
        this.ranges = port.ranges();
        this.power = port.power();
    }
}
