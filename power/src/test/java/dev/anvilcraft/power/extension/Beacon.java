package dev.anvilcraft.power.extension;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.RangeIntersections;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// 独立扩展，刻意不与 SideRelay 配对，也不提供客户端网格。
record Beacon(Sphere body) implements PowerRange {
    static {
        RangeIntersections.register(Beacon.class, Sphere.class, (a, b) -> a.body.intersects(b));
        RangeIntersections.register(Beacon.class, OrientedBox.class, (a, b) -> a.body.intersects(b));
        RangeIntersections.register(Beacon.class, Beacon.class, (a, b) -> a.body.intersects(b.body));
    }

    @Override
    public Vec3 center() {
        return this.body.center();
    }

    @Override
    public AABB bounds() {
        return this.body.bounds();
    }

    @Override
    public Beacon at(Vec3 center) {
        return new Beacon(this.body.at(center));
    }

    @Override
    public boolean contains(Vec3 point) {
        return this.body.contains(point);
    }
}
