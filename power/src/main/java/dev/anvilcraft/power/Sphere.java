package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 球形供电范围，半径以方块为单位。 */
public record Sphere(Vec3 center, double radius) implements PowerRange {
    public Sphere {
        if (!Double.isFinite(center.lengthSqr()) || !Double.isFinite(radius) || radius <= 0) {
            throw new IllegalArgumentException("球心必须有限，半径必须为有限正数");
        }
    }

    @Override
    public AABB bounds() {
        return AABB.ofSize(center, 2 * radius, 2 * radius, 2 * radius);
    }

    @Override
    public Sphere at(Vec3 center) {
        return new Sphere(center, radius);
    }

    @Override
    public boolean contains(Vec3 point) {
        return center.distanceToSqr(point) <= radius * radius;
    }

    boolean overlaps(Sphere other) {
        double distance = radius + other.radius;
        return center.distanceToSqr(other.center) < distance * distance;
    }
}
