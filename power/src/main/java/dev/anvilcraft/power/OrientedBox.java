package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionfc;
import org.joml.Vector3d;

/// 由中心、三个局部半边长和旋转定义的有向盒。四元数从局部坐标转到世界坐标。
/// 构造时复制并归一化四元数，后续修改传入的对象不会改变范围。
public final class OrientedBox implements PowerRange {
    private final Vec3 center;
    private final Vec3 halfSize;
    private final Quaterniond rotation;
    private final Vec3[] axes;
    private final AABB bounds;
    private final double tolerance;

    /// 使用单精度四元数创建有向盒，内部以双精度进行几何运算。
    ///
    /// @param center 中心的世界坐标
    /// @param halfSize 沿局部 X、Y、Z 轴的半边长，单位为方块
    /// @param rotation 有限的非零旋转四元数
    /// @throws IllegalArgumentException 坐标或旋转无效，或任一半边长不是有限正数
    public OrientedBox(Vec3 center, Vec3 halfSize, Quaternionfc rotation) {
        this(center, halfSize, new Quaterniond(rotation));
    }

    /// 使用双精度四元数创建有向盒。
    ///
    /// @param center 中心的世界坐标
    /// @param halfSize 沿局部 X、Y、Z 轴的半边长，单位为方块
    /// @param rotation 有限的非零旋转四元数
    /// @throws IllegalArgumentException 坐标或旋转无效，或任一半边长不是有限正数
    public OrientedBox(Vec3 center, Vec3 halfSize, Quaterniondc rotation) {
        if (!Double.isFinite(center.lengthSqr()) || !Double.isFinite(halfSize.lengthSqr())
            || halfSize.x <= 0 || halfSize.y <= 0 || halfSize.z <= 0) {
            throw new IllegalArgumentException("中心必须有限，半边长必须为有限正数");
        }
        if (!Double.isFinite(rotation.lengthSquared()) || rotation.lengthSquared() == 0) {
            throw new IllegalArgumentException("旋转四元数必须有限且非零");
        }
        this.center = center;
        this.halfSize = halfSize;
        // 直角旋转后的轴分量可能残留舍入误差。容差随盒子尺寸变化，与离世界原点的距离无关。
        this.tolerance = 16 * Math.ulp(halfSize.length());
        this.rotation = new Quaterniond(rotation).normalize();
        this.axes = new Vec3[]{this.axis(1, 0, 0), this.axis(0, 1, 0), this.axis(0, 0, 1)};
        Vec3 extent = new Vec3(
            this.projection(new Vec3(1, 0, 0)),
            this.projection(new Vec3(0, 1, 0)),
            this.projection(new Vec3(0, 0, 1))
        );
        this.bounds = new AABB(center.subtract(extent), center.add(extent));
    }

    /// 创建未旋转的立方体范围。
    ///
    /// @param center 中心的世界坐标
    /// @param halfSide 从中心到任一面的距离，单位为方块
    /// @return 边长为 `2 * halfSide` 的轴对齐立方体
    /// @throws IllegalArgumentException 中心无效或半边长不是有限正数
    public static OrientedBox cube(Vec3 center, double halfSide) {
        return new OrientedBox(center, new Vec3(halfSide, halfSide, halfSide), new Quaterniond());
    }

    private Vec3 axis(double x, double y, double z) {
        Vector3d vector = this.rotation.transform(new Vector3d(x, y, z));
        return new Vec3(vector.x, vector.y, vector.z);
    }

    /// 获取旋转所围绕的中心。
    ///
    /// @return 盒中心的世界坐标
    @Override
    public Vec3 center() {
        return this.center;
    }

    /// 获取旋转前的局部尺寸。
    ///
    /// @return 沿三个局部轴的半边长，不是世界外包盒的半边长
    public Vec3 halfSize() {
        return this.halfSize;
    }

    /// 获取从局部坐标到世界坐标的旋转。
    ///
    /// @return 已归一化的四元数副本，调用方可自由修改
    public Quaterniond rotation() {
        return new Quaterniond(this.rotation);
    }

    /// 获取旋转后的外包盒。
    ///
    /// @return 包含所有顶点的世界轴对齐包围盒
    @Override
    public AABB bounds() {
        return this.bounds;
    }

    /// 将盒中心移到指定位置。
    ///
    /// @param center 新中心的世界坐标
    /// @return 保留局部半边长和朝向的新盒子
    @Override
    public OrientedBox at(Vec3 center) {
        return new OrientedBox(center, this.halfSize, this.rotation);
    }

    private double projection(Vec3 axis) {
        return Math.abs(this.axes[0].dot(axis)) * this.halfSize.x
            + Math.abs(this.axes[1].dot(axis)) * this.halfSize.y
            + Math.abs(this.axes[2].dot(axis)) * this.halfSize.z;
    }

    private double distanceSquared(Vec3 point) {
        Vec3 delta = point.subtract(this.center);
        double x = Math.max(0, Math.abs(delta.dot(this.axes[0])) - this.halfSize.x);
        double y = Math.max(0, Math.abs(delta.dot(this.axes[1])) - this.halfSize.y);
        double z = Math.max(0, Math.abs(delta.dot(this.axes[2])) - this.halfSize.z);
        return x * x + y * y + z * z;
    }

    /// 在盒的局部坐标系中检查点的位置。
    ///
    /// @param point 世界坐标
    /// @return 点在盒内、面、棱或顶点上时为 `true`
    @Override
    public boolean contains(Vec3 point) {
        return this.distanceSquared(point) <= this.tolerance * this.tolerance;
    }

    boolean overlaps(Sphere sphere) {
        double distance = this.distanceSquared(sphere.center());
        double radius = sphere.radius() - this.tolerance;
        return distance == 0 || (radius > 0 && distance < radius * radius);
    }

    boolean overlaps(OrientedBox other) {
        Vec3 delta = other.center.subtract(this.center);
        // 除六个面法向量外，斜交的两条棱也可能给出唯一的分离轴。
        for (int i = 0; i < 3; i++) {
            if (this.separates(other, delta, this.axes[i]) || this.separates(other, delta, other.axes[i])) {
                return false;
            }
            for (Vec3 axis : other.axes) {
                Vec3 cross = this.axes[i].cross(axis);
                if (cross.lengthSqr() > 1e-24 && this.separates(other, delta, cross)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean separates(OrientedBox other, Vec3 delta, Vec3 axis) {
        double overlap = this.projection(axis) + other.projection(axis) - Math.abs(delta.dot(axis));
        return overlap <= (this.tolerance + other.tolerance) * axis.length();
    }
}
