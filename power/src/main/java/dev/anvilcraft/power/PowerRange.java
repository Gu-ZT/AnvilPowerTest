package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 元件的不可变世界空间范围。连通要求内部重叠，仅接触的相邻方块不会导电。 */
public sealed interface PowerRange permits OrientedBox, Sphere {
    Vec3 center();

    AABB bounds();

    PowerRange at(Vec3 center);

    boolean contains(Vec3 point);

    default boolean intersects(PowerRange other) {
        if (!bounds().intersects(other.bounds())) {
            return false;
        }
        return switch (this) {
            case Sphere a -> switch (other) {
                case Sphere b -> a.overlaps(b);
                case OrientedBox b -> b.overlaps(a);
            };
            case OrientedBox a -> switch (other) {
                case Sphere b -> a.overlaps(b);
                case OrientedBox b -> a.overlaps(b);
            };
        };
    }
}
