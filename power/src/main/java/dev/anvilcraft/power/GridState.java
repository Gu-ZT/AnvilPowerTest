package dev.anvilcraft.power;

/// 一次结算后的不可变电网快照。各端口的发电和用电分开求和，不包含累计能量。
///
/// @param id 最小的传电端口编号，独立设备使用自身编号，仅在所属 [PowerNetwork] 中有效
/// @param size 接入端口数量，包括不消耗功率的中继
/// @param generation 全网瞬时发电功率
/// @param demand 受本网供电范围覆盖的瞬时需求之和
/// @param splitRanges 是否存在只能传电、不能供电的传电端口
public record GridState(long id, int size, long generation, long demand, boolean splitRanges) {
    /// 尚未接入或已经断开的端口使用的空快照，编号为 `0`。
    public static final GridState DISCONNECTED = new GridState(0, 0, 0, 0);

    /// 创建所有传电端口均可供电的电网快照。
    ///
    /// @param id 电网编号
    /// @param size 成员数
    /// @param generation 总发电功率
    /// @param demand 有效用电需求
    public GridState(long id, int size, long generation, long demand) {
        this(id, size, generation, demand, false);
    }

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
