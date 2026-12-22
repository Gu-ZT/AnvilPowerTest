package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

/// 由两个端点表示的线段，供中继连线和范围外壳共用。相等性区分端点顺序。
///
/// @param start 起点坐标
/// @param end 终点坐标
public record LineSegment(Vec3 start, Vec3 end) {
    /// 计算从起点指向终点的单位向量。
    ///
    /// @return 归一化的方向，零长度线段返回 [Vec3#ZERO]
    public Vec3 direction() {
        Vec3 delta = this.end.subtract(this.start);
        double length = delta.length();
        if (length == 0) {
            return Vec3.ZERO;
        }
        return delta.scale(1 / length);
    }
}
