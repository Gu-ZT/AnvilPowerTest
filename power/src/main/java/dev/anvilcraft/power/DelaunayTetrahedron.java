package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.Set;

/// 四个递增的顶点索引和外接球参数。以最后一个顶点为基点，避免大坐标平方相减。
record DelaunayTetrahedron(int a, int b, int c, int d, Vec3 base, Vec3 diameter) {
    boolean containsInCircumsphere(Vec3 point) {
        double dx = point.x - this.base.x;
        double dy = point.y - this.base.y;
        double dz = point.z - this.base.z;
        double x = dx * this.diameter.x;
        double y = dy * this.diameter.y;
        double z = dz * this.diameter.z;
        double squared = dx * dx + dy * dy + dz * dz;
        double tolerance = 1e-11 * (squared + Math.abs(x) + Math.abs(y) + Math.abs(z));
        return squared - (x + y + z) <= tolerance;
    }

    void toggleFaces(Set<DelaunayFace> boundary) {
        toggle(boundary, new DelaunayFace(this.a, this.b, this.c));
        toggle(boundary, new DelaunayFace(this.a, this.b, this.d));
        toggle(boundary, new DelaunayFace(this.a, this.c, this.d));
        toggle(boundary, new DelaunayFace(this.b, this.c, this.d));
    }

    private static void toggle(Set<DelaunayFace> boundary, DelaunayFace face) {
        // 被两个待删除四面体共享的面位于空腔内部。
        if (!boundary.add(face)) {
            boundary.remove(face);
        }
    }
}
