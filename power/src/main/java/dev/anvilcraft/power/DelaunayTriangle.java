package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.phys.Vec3;

/// 平面空腔的一个三角形。外接圆右界越过扫描线后，不再参与后续插入。
record DelaunayTriangle(int a, int b, int c, Vec3 base, double dx, double dy, double right) {
    boolean contains(Vec3 p) {
        double x = p.x - this.base.x;
        double y = p.y - this.base.y;
        double r2 = x * x + y * y;
        return r2 - x * this.dx - y * this.dy <= 1e-11 * (r2 + Math.abs(x * this.dx) + Math.abs(y * this.dy));
    }

    void toggle(LongSet edges) {
        toggle(edges, this.a, this.b);
        toggle(edges, this.a, this.c);
        toggle(edges, this.b, this.c);
    }

    private static void toggle(LongSet edges, int a, int b) {
        long key = (long) a << 32 | b;
        if (!edges.add(key)) {
            edges.remove(key);
        }
    }
}
