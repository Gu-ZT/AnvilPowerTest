package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/// 从上次插入附近选取一个命中的外接球，沿共享面遍历连通空腔，无需逐点扫描全部外接球。
final class DelaunaySpace {
    private final List<Vec3> points;
    private final List<DelaunayTetrahedron> cells = new ArrayList<>();
    private final List<DelaunayTetrahedron> cavity = new ArrayList<>();
    private final Long2ObjectOpenHashMap<DelaunayTetrahedron> open = new Long2ObjectOpenHashMap<>();

    DelaunaySpace(List<Vec3> points) {
        this.points = points;
    }

    void subdivide(DelaunayEdges edges) {
        this.add(new DelaunayTetrahedron(0, 1, 2, 3, this.points.get(3), this.points.get(3).scale(-2)));
        for (int i = 4; i < this.points.size(); i++) {
            this.locate(i);
            this.open.clear();
            for (var cell : this.cavity) {
                this.stitch(cell, 0, cell.a, cell.b, cell.c, i);
                this.stitch(cell, 1, cell.a, cell.b, cell.d, i);
                this.stitch(cell, 2, cell.a, cell.c, cell.d, i);
                this.stitch(cell, 3, cell.b, cell.c, cell.d, i);
            }
        }
        for (var cell : this.cells) {
            cell.finish(edges);
        }
    }

    private void locate(int i) {
        Vec3 point = this.points.get(i);
        this.cavity.clear();
        for (int j = this.cells.size() - 1; j >= 0; j--) {
            var cell = this.cells.get(j);
            if (cell.containsInCircumsphere(point)) {
                this.remove(cell);
                break;
            }
        }
        for (int j = 0; j < this.cavity.size(); j++) {
            for (var neighbor : this.cavity.get(j).adjacent) {
                if (neighbor != null && !neighbor.removed && neighbor.visited != i) {
                    neighbor.visited = i;
                    if (neighbor.containsInCircumsphere(point)) {
                        this.remove(neighbor);
                    }
                }
            }
        }
    }

    private void remove(DelaunayTetrahedron cell) {
        var last = this.cells.getLast();
        last.index = cell.index;
        this.cells.set(cell.index, last);
        this.cells.removeLast();
        cell.removed = true;
        this.cavity.add(cell);
    }

    private void add(DelaunayTetrahedron cell) {
        cell.index = this.cells.size();
        this.cells.add(cell);
    }

    private void stitch(DelaunayTetrahedron old, int slot, int a, int b, int c, int d) {
        var outside = old.adjacent[slot];
        if (outside != null && outside.removed) {
            return;
        }
        Vec3 base = this.points.get(d);
        Vec3 u = this.points.get(a).subtract(base);
        Vec3 v = this.points.get(b).subtract(base);
        Vec3 w = this.points.get(c).subtract(base);
        Vec3 cross = v.cross(w);
        double determinant = u.dot(cross);
        if (Math.abs(determinant) <= 1e-13 * Math.sqrt(u.lengthSqr() * v.lengthSqr() * w.lengthSqr())) {
            if (outside != null) {
                outside.replace(old, null);
            }
            return;
        }
        Vec3 diameter = cross.scale(u.lengthSqr()).add(w.cross(u).scale(v.lengthSqr()))
            .add(u.cross(v).scale(w.lengthSqr())).scale(1 / determinant);
        var cell = new DelaunayTetrahedron(a, b, c, d, base, diameter);
        this.add(cell);
        if (outside != null) {
            outside.replace(old, cell);
            cell.adjacent[0] = outside;
        }
        cell.pair(this.open, 1, a, b);
        cell.pair(this.open, 2, a, c);
        cell.pair(this.open, 3, b, c);
    }
}
