package dev.anvilcraft.power;

/// 一次结算后的不可变电网快照。各端口的发电和用电分开求和，不包含累计能量。
///
/// @param id 当前成员中最小的端口编号，仅在所属 [PowerNetwork] 中有效
/// @param size 接入端口数量，包括不消耗功率的中继
/// @param generation 全网瞬时发电功率
/// @param demand 全网瞬时用电需求
public record GridState(long id, int size, long generation, long demand) {
    /// 尚未接入或已经断开的端口使用的空快照，编号为 `0`。
    public static final GridState DISCONNECTED = new GridState(0, 0, 0, 0);

    /// 计算全网的功率余量。
    ///
    /// @return 发电功率减去用电需求，负数表示缺电
    public long balance() {
        return this.generation - this.demand;
    }

    /// 判断电网是否能满足当前需求。只有中继的零负载电网也可以工作，但不代表有发电。
    ///
    /// @return 已接入且功率余量非负时为 `true`
    public boolean working() {
        return this.size > 0 && this.generation >= this.demand;
    }
}
