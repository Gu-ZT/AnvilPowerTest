package dev.anvilcraft.powertest.client;

/// 一帧范围可见性筛选的计数快照。
record PowerRangeVisibilityStats(
    String mode,
    int candidates,
    int visible,
    int frustumRejected,
    int occlusionTests,
    int occlusionRejected
) {}
