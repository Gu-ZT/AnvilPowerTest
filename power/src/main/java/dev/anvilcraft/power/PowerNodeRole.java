package dev.anvilcraft.power;

/// 电力网络中宿主节点的职责分类，用于配电、中继拉线、蓄电与状态统计。
public enum PowerNodeRole {
    /// 核心汇流节点。
    CORE,
    /// 发电节点。
    GENERATOR,
    /// 用电负载节点。
    CONSUMER,
    /// 仅负责跨距传电的中继节点。
    RELAY,
    /// 同时提供传电与局部供电覆盖的配电桩节点。
    PYLON,
    /// 蓄电缓冲节点。
    BATTERY
}
