package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/// 从最后一个顶点计算相对外接球。邻接槽依次对应 ABC、ABD、ACD、BCD 面。
final class DelaunayTetrahedron {
    final DelaunayTetrahedron[] adjacent = new DelaunayTetrahedron[4];
    private Vec3 base = Vec3.ZERO;
    private double diameterX;
    private double diameterY;
    private double diameterZ;
    int a;
    int b;
    int c;
    int d;
    int index;
    int visited;
    boolean removed;

    void init(int a, int b, int c, int d, Vec3 base, double dx, double dy, double dz) {
        this.a = a;
        this.b = b;
        this.c = c;
        this.d = d;
        this.base = base;
        this.diameterX = dx;
        this.diameterY = dy;
        this.diameterZ = dz;
        this.removed = false;
        this.visited = 0;
        Arrays.fill(this.adjacent, null);
    }

    boolean containsInCircumsphere(Vec3 point) {
        double dx = point.x - this.base.x;
        double dy = point.y - this.base.y;
        double dz = point.z - this.base.z;
        double x = dx * this.diameterX;
        double y = dy * this.diameterY;
        double z = dz * this.diameterZ;
        double squared = dx * dx + dy * dy + dz * dz;
        double tolerance = 1e-11 * (squared + Math.abs(x) + Math.abs(y) + Math.abs(z));
        return squared - (x + y + z) <= tolerance;
    }

    void finish(DelaunayEdges edges) {
        edges.add(this.a, this.b);
        edges.add(this.a, this.c);
        edges.add(this.a, this.d);
        edges.add(this.b, this.c);
        edges.add(this.b, this.d);
        edges.add(this.c, this.d);
    }

    // 顶点按插入序号严格递增，三个共用顶点即可确定对侧槽位。
    int face(int first, int second, int third) {
        if (this.d != third) {
            return 0;
        }
        if (this.c != second) {
            return 1;
        }
        return this.a == first ? 2 : 3;
    }
}
