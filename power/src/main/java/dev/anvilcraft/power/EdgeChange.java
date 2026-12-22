package dev.anvilcraft.power;

/// 仅跨网新边需要并网；无法证明旧分量连通时，统一重建所有受影响分量。
enum EdgeChange {
    LOCAL,
    MERGE,
    REBUILD
}
