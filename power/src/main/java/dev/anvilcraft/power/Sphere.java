package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// 球形接入范围。点查询与相交检测使用解析球面，不受客户端分片精度影响。
///
/// @param center 球心的世界坐标
/// @param radius 半径，单位为方块
public record Sphere(Vec3 center, double radius) implements PowerRange {
    /// 创建球形范围。
    ///
    /// @param center 球心的世界坐标
    /// @param radius 有限的正半径
    /// @throws IllegalArgumentException 球心无效或半径不是有限正数
    public Sphere {
        if (!Double.isFinite(center.lengthSqr()) || !Double.isFinite(radius) || radius <= 0) {
            throw new IllegalArgumentException("球心必须有限，半径必须为有限正数");
        }
    }

    /// 获取球体的外包盒。
    ///
    /// @return 与球同心、边长为直径的轴对齐立方体
    @Override
    public AABB bounds() {
        return AABB.ofSize(this.center, 2 * this.radius, 2 * this.radius, 2 * this.radius);
    }

    /// 将球心移到指定位置。
    ///
    /// @param center 新球心的世界坐标
    /// @return 半径不变的新球体
    @Override
    public Sphere at(Vec3 center) {
        return new Sphere(center, this.radius);
    }

    /// 检查点与球心的距离。
    ///
    /// @param point 世界坐标
    /// @return 点在球内或球面上时为 `true`
    @Override
    public boolean contains(Vec3 point) {
        return this.center.distanceToSqr(point) <= this.radius * this.radius;
    }

    boolean overlaps(Sphere other) {
        return this.overlaps(other.center.x, other.center.y, other.center.z, other.radius);
    }

    boolean overlaps(double x, double y, double z, double radius) {
        double dx = this.center.x - x;
        double dy = this.center.y - y;
        double dz = this.center.z - z;
        double distance = this.radius + radius;
        return dx * dx + dy * dy + dz * dz < distance * distance;
    }
}
