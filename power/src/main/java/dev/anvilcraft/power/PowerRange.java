package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// 元件在世界坐标中的不可变接入范围，长度以方块为单位。
/// 点查询包含边界，而两个范围必须有重叠体积才能导电。
public sealed interface PowerRange permits OrientedBox, Sphere {
    /// 获取范围的位置，也是中继连线的端点。
    ///
    /// @return 中心的世界坐标
    Vec3 center();

    /// 获取用于空间索引和视锥剔除的外包盒，不能单独用来判断导通。
    ///
    /// @return 包含整个范围的世界轴对齐包围盒
    AABB bounds();

    /// 平移范围，原范围不变。
    ///
    /// @param center 新的世界坐标中心
    /// @return 形状、尺寸和朝向不变的新范围
    /// @throws IllegalArgumentException 新中心不是有效的有限坐标
    PowerRange at(Vec3 center);

    /// 判断一个点是否落在范围内或边界上。
    ///
    /// @param point 世界坐标
    /// @return 范围覆盖该点时为 `true`
    boolean contains(Vec3 point);

    /// 先以外包盒筛选，再按实际形状检测导通。相切、贴面或仅接触棱角均不导通。
    ///
    /// @param other 要比较的另一个范围
    /// @return 两个范围的内部重叠时为 `true`
    default boolean intersects(PowerRange other) {
        if (this instanceof Sphere sphere && other instanceof Sphere ball) {
            return sphere.overlaps(ball);
        }
        if (!this.bounds().intersects(other.bounds())) {
            return false;
        }
        return switch (this) {
            case Sphere sphere -> switch (other) {
                case Sphere ball -> sphere.overlaps(ball);
                case OrientedBox box -> box.overlaps(sphere);
            };
            case OrientedBox box -> switch (other) {
                case Sphere sphere -> box.overlaps(sphere);
                case OrientedBox otherBox -> box.overlaps(otherBox);
            };
        };
    }
}
