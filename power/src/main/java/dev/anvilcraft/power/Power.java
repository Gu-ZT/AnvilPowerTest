package dev.anvilcraft.power;

/// 元件申报的瞬时功率。储能设备自行计量能量，只在这里申报当前输入或输出。
///
/// @param generation 向电网提供的非负功率
/// @param demand 向电网请求的非负功率
public record Power(int generation, int demand) {
    /// 既不发电也不用电的功率申报，适用于中继或停机的元件。
    public static final Power IDLE = new Power(0, 0);

    /// 创建一份功率申报，不在发电和用电之间抵扣。
    ///
    /// @param generation 发电功率
    /// @param demand 用电需求
    /// @throws IllegalArgumentException 任一功率为负数
    public Power {
        if (generation < 0 || demand < 0) {
            throw new IllegalArgumentException("发电和用电功率不能为负数");
        }
    }
}
