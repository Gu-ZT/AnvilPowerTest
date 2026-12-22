package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.anvilcraft.power.client.ClippingPlane.EPSILON;

/// 一个待裁剪的凸体。实例身份标识同一位置、同一顺序的几何数据，用于跨帧复用。
final class RangeSolid {
    final int index;
    final PowerRange range;
    final AABB bounds;
    final RangeMesh mesh;
    final List<ClippingPlane> planes;
    final double innerRadiusSquared;

    RangeSolid(int index, PowerRange range) {
        this.index = index;
        this.range = range;
        this.bounds = range.bounds();
        this.mesh = RangeMesh.of(range);
        this.planes = new ArrayList<>(this.mesh.faces().size());
        double radius = Double.POSITIVE_INFINITY;
        for (List<Vec3> face : this.mesh.faces()) {
            ClippingPlane plane = ClippingPlane.of(face, range.center());
            this.planes.add(plane);
            radius = Math.min(radius, -plane.distance(range.center()));
        }
        double innerRadius = Math.max(0, radius - EPSILON);
        this.innerRadiusSquared = innerRadius * innerRadius;
    }
}
