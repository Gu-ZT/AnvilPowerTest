package dev.anvilcraft.power.client;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/// 凸面片所在的平面，单位法向量始终朝外。
record ClippingPlane(Vec3 point, Vec3 normal) {
    static final double EPSILON = 1e-7;

    static ClippingPlane of(List<Vec3> face, Vec3 center) {
        Vec3 origin = face.getFirst();
        Vec3 normal = face.get(1).subtract(origin).cross(face.get(2).subtract(origin));
        if (normal.dot(origin.subtract(center)) <= 0) {
            normal = normal.reverse();
        }
        return new ClippingPlane(origin, normal.scale(1 / normal.length()));
    }

    double distance(Vec3 vertex) {
        return (vertex.x - this.point.x) * this.normal.x
            + (vertex.y - this.point.y) * this.normal.y
            + (vertex.z - this.point.z) * this.normal.z;
    }
}
