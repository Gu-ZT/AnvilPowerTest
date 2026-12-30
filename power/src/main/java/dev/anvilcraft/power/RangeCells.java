package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/// 每个体积只占中心所在的单元。传电、供电和碰撞体积按相同的分层规则查询。
class RangeCells<T> {
    final double side;
    final Map<RangeCell, T> cells = new HashMap<>();

    RangeCells(double side) {
        this.side = side;
    }

    void visit(AABB bounds, Consumer<T> visit) {
        double half = this.side / 2;
        int x0 = RangeCell.cell(bounds.minX - half, this.side);
        int y0 = RangeCell.cell(bounds.minY - half, this.side);
        int z0 = RangeCell.cell(bounds.minZ - half, this.side);
        int x1 = RangeCell.cell(bounds.maxX + half, this.side);
        int y1 = RangeCell.cell(bounds.maxY + half, this.side);
        int z1 = RangeCell.cell(bounds.maxZ + half, this.side);
        // 超大查询只访问已分配的桶，避免遍历大量空单元，计数不用 int 连乘。
        double volume = (1d + x1 - x0) * (1d + y1 - y0) * (1d + z1 - z0);
        if (!Double.isFinite(this.side)) {
            for (var bucket : this.cells.values()) {
                visit.accept(bucket);
            }
            return;
        }
        // 大球查询稀疏的小盒层时，只筛选已有单元，避免为大量空格分配键或逐一测试远端盒子。
        if (volume > 4096 || (volume >= 64 && volume > this.cells.size() * 2d)) {
            for (var entry : this.cells.entrySet()) {
                RangeCell cell = entry.getKey();
                if (cell.x() >= x0 && cell.x() <= x1 && cell.y() >= y0 && cell.y() <= y1 && cell.z() >= z0 && cell.z() <= z1) {
                    visit.accept(entry.getValue());
                }
            }
            return;
        }
        for (long x = x0; x <= x1; x++) {
            for (long y = y0; y <= y1; y++) {
                for (long z = z0; z <= z1; z++) {
                    var bucket = this.cells.get(new RangeCell((int) x, (int) y, (int) z));
                    if (bucket != null) {
                        visit.accept(bucket);
                    }
                }
            }
        }
    }
}
