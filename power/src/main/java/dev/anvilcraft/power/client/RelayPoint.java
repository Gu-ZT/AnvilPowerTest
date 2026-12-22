package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;

/// 连线端点的不可变帧快照。身份独立于坐标，端点交叉运动时不会互换。
///
/// @param id 在渲染器生命周期内不复用的端点编号，不是电网编号
/// @param range 当前插值后的显示范围
public record RelayPoint(long id, PowerRange range) {}
