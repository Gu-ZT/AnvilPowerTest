package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/// 从上次插入附近选取一个命中的外接球，沿共享面遍历连通空腔，无需逐点扫描全部外接球。
final class DelaunaySpace {
    private final List<Vec3> points;
    private final List<DelaunayTetrahedron> cells;
    private final List<DelaunayTetrahedron> spare = new ArrayList<>();
    private final List<DelaunayTetrahedron> cavity = new ArrayList<>();
    private final DelaunayFront front = new DelaunayFront();

    DelaunaySpace(List<Vec3> points) {
        this.points = points;
        this.cells = new ArrayList<>(points.size() * 6);
    }

    void subdivide(DelaunayEdges edges) {
        Vec3 base = this.points.get(3);
        this.allocate().init(0, 1, 2, 3, base, -2 * base.x, -2 * base.y, -2 * base.z);
        for (int i = 4; i < this.points.size(); i++) {
            this.locate(i);
            this.front.reserve(this.cavity.size());
            for (var cell : this.cavity) {
                this.stitch(cell, 0, cell.a, cell.b, cell.c, i);
                this.stitch(cell, 1, cell.a, cell.b, cell.d, i);
                this.stitch(cell, 2, cell.a, cell.c, cell.d, i);
                this.stitch(cell, 3, cell.b, cell.c, cell.d, i);
            }
            // 全部边界面缝合后才可复用旧单元，否则会把同一空腔中的邻居误认为外部单元。
            for (var retired : this.cavity) {
                this.spare.add(retired);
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

    private DelaunayTetrahedron allocate() {
        var cell = this.spare.isEmpty() ? new DelaunayTetrahedron() : this.spare.removeLast();
        cell.index = this.cells.size();
        this.cells.add(cell);
        return cell;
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
        double uu = u.lengthSqr();
        double vv = v.lengthSqr();
        double ww = w.lengthSqr();
        if (Math.abs(determinant) <= 1e-13 * Math.sqrt(uu * vv * ww)) {
            if (outside != null) {
                outside.adjacent[outside.face(a, b, c)] = null;
            }
            return;
        }
        Vec3 wu = w.cross(u);
        Vec3 uv = u.cross(v);
        double scale = 1 / determinant;
        var cell = this.allocate();
        cell.init(a, b, c, d, base,
            (cross.x * uu + wu.x * vv + uv.x * ww) * scale,
            (cross.y * uu + wu.y * vv + uv.y * ww) * scale,
            (cross.z * uu + wu.z * vv + uv.z * ww) * scale);
        if (outside != null) {
            outside.adjacent[outside.face(a, b, c)] = cell;
            cell.adjacent[0] = outside;
        }
        this.front.pair(cell, 1, a, b);
        this.front.pair(cell, 2, a, c);
        this.front.pair(cell, 3, b, c);
    }
}
