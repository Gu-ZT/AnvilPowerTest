package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// 从最后一个顶点计算相对外接球。邻接槽依次对应 ABC、ABD、ACD、BCD 面。
final class DelaunayTetrahedron {
    final int a;
    final int b;
    final int c;
    final int d;
    final DelaunayTetrahedron[] adjacent = new DelaunayTetrahedron[4];
    private final Vec3 base;
    private final Vec3 diameter;
    int index;
    int visited;
    boolean removed;

    DelaunayTetrahedron(int a, int b, int c, int d, Vec3 base, Vec3 diameter) {
        this.a = a;
        this.b = b;
        this.c = c;
        this.d = d;
        this.base = base;
        this.diameter = diameter;
    }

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

    void finish(DelaunayEdges edges) {
        edges.add(this.a, this.b);
        edges.add(this.a, this.c);
        edges.add(this.a, this.d);
        edges.add(this.b, this.c);
        edges.add(this.b, this.d);
        edges.add(this.c, this.d);
    }

    void replace(DelaunayTetrahedron old, @Nullable DelaunayTetrahedron next) {
        for (int i = 0; i < this.adjacent.length; i++) {
            if (this.adjacent[i] == old) {
                this.adjacent[i] = next;
                return;
            }
        }
        throw new IllegalStateException("Inconsistent Delaunay neighbors");
    }

    // 所有新单元共享最后一个顶点，另两个面顶点即可唯一定位待连接的面。
    void pair(Long2ObjectMap<DelaunayTetrahedron> open, int slot, int first, int second) {
        long key = (long) first << 32 | second;
        var other = open.remove(key);
        if (other == null) {
            open.put(key, this);
            return;
        }
        this.adjacent[slot] = other;
        if (other.a != first) {
            other.adjacent[3] = this;
        } else if (other.b == second) {
            other.adjacent[1] = this;
        } else {
            other.adjacent[2] = this;
        }
    }
}
