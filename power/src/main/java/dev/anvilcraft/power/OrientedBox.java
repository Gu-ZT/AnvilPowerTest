package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionfc;
import org.joml.Vector3d;

/** 以中心和三个局部半边长定义的有向包围盒，四元数将局部坐标旋转到世界坐标。 */
public final class OrientedBox implements PowerRange {
    private final Vec3 center;
    private final Vec3 halfSize;
    private final Quaterniond rotation;
    private final Vec3[] axes;
    private final AABB bounds;
    private final double tolerance;

    public OrientedBox(Vec3 center, Vec3 halfSize, Quaternionfc rotation) {
        this(center, halfSize, new Quaterniond(rotation));
    }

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
        this.axes = new Vec3[]{axis(1, 0, 0), axis(0, 1, 0), axis(0, 0, 1)};
        Vec3 extent = new Vec3(projection(new Vec3(1, 0, 0)), projection(new Vec3(0, 1, 0)), projection(new Vec3(0, 0, 1)));
        this.bounds = new AABB(center.subtract(extent), center.add(extent));
    }

    public static OrientedBox cube(Vec3 center, double halfSide) {
        return new OrientedBox(center, new Vec3(halfSide, halfSide, halfSide), new Quaterniond());
    }

    private Vec3 axis(double x, double y, double z) {
        Vector3d vector = rotation.transform(new Vector3d(x, y, z));
        return new Vec3(vector.x, vector.y, vector.z);
    }

    @Override
    public Vec3 center() {
        return center;
    }

    public Vec3 halfSize() {
        return halfSize;
    }

    public Quaterniond rotation() {
        return new Quaterniond(rotation);
    }

    @Override
    public AABB bounds() {
        return bounds;
    }

    @Override
    public OrientedBox at(Vec3 center) {
        return new OrientedBox(center, halfSize, rotation);
    }

    private double projection(Vec3 axis) {
        return Math.abs(axes[0].dot(axis)) * halfSize.x
            + Math.abs(axes[1].dot(axis)) * halfSize.y
            + Math.abs(axes[2].dot(axis)) * halfSize.z;
    }

    private double distanceSquared(Vec3 point) {
        Vec3 delta = point.subtract(center);
        double x = Math.max(0, Math.abs(delta.dot(axes[0])) - halfSize.x);
        double y = Math.max(0, Math.abs(delta.dot(axes[1])) - halfSize.y);
        double z = Math.max(0, Math.abs(delta.dot(axes[2])) - halfSize.z);
        return x * x + y * y + z * z;
    }

    @Override
    public boolean contains(Vec3 point) {
        return distanceSquared(point) <= tolerance * tolerance;
    }

    boolean overlaps(Sphere sphere) {
        double distance = distanceSquared(sphere.center());
        double radius = sphere.radius() - tolerance;
        return distance == 0 || (radius > 0 && distance < radius * radius);
    }

    boolean overlaps(OrientedBox other) {
        Vec3 delta = other.center.subtract(center);
        // 除六个面法向量外，斜交的两条棱也可能给出唯一的分离轴。
        for (int i = 0; i < 3; i++) {
            if (separates(other, delta, axes[i]) || separates(other, delta, other.axes[i])) {
                return false;
            }
            for (Vec3 axis : other.axes) {
                Vec3 cross = axes[i].cross(axis);
                if (cross.lengthSqr() > 1e-24 && separates(other, delta, cross)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean separates(OrientedBox other, Vec3 delta, Vec3 axis) {
        double overlap = projection(axis) + other.projection(axis) - Math.abs(delta.dot(axis));
        return overlap <= (tolerance + other.tolerance) * axis.length();
    }
}
