package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 同一层中所有形状的轴向半径都不超过单元边长的一半。只扩张查询，不重复存储形状。
final class RangeLayer {
    private final double side;
    private final Map<RangeCell, RangeBucket> cells = new HashMap<>();

    RangeLayer(double side) {
        this.side = side;
    }

    // 单层球网：半径均不超过单元边长的一半，中心相隔两格及以上不可能严格相交。
    // 先确定非空桶，再按提交顺序只与之前的端口连边。邻桶列表在本次构建后立即释放。
    void prepareCells(Set<PowerPort> ports) {
        for (PowerPort port : ports) {
            this.cells.computeIfAbsent(RangeCell.of(port.position(), this.side), ignored -> new RangeBucket());
        }
    }

    void insertSphere(PowerPort port, Map<RangeCell, List<RangeBucket>> nearby, List<PowerPort> hits) {
        RangeCell cell = RangeCell.of(port.position(), this.side);
        for (RangeBucket bucket : nearby.computeIfAbsent(cell, this::nearby)) {
            bucket.collect(port, null, hits);
        }
        this.cells.get(cell).add(port);
    }

    private List<RangeBucket> nearby(RangeCell cell) {
        List<RangeBucket> buckets = new ArrayList<>();
        // 使用 long 循环，饱和到 int 极值时既不绕回也不重复查询同一单元。
        for (long x = Math.max(Integer.MIN_VALUE, cell.x() - 1L); x <= Math.min(Integer.MAX_VALUE, cell.x() + 1L); x++) {
            for (long y = Math.max(Integer.MIN_VALUE, cell.y() - 1L); y <= Math.min(Integer.MAX_VALUE, cell.y() + 1L); y++) {
                for (long z = Math.max(Integer.MIN_VALUE, cell.z() - 1L); z <= Math.min(Integer.MAX_VALUE, cell.z() + 1L); z++) {
                    RangeBucket bucket = this.cells.get(new RangeCell((int) x, (int) y, (int) z));
                    if (bucket != null) {
                        buckets.add(bucket);
                    }
                }
            }
        }
        return buckets;
    }

    void add(RangeCell cell, PowerPort port) {
        this.cells.computeIfAbsent(cell, key -> new RangeBucket()).add(port);
    }

    void update(RangeCell cell, PowerPort port) {
        this.cells.get(cell).update(port);
    }

    boolean remove(RangeCell cell, PowerPort port) {
        if (this.cells.get(cell).remove(port)) {
            this.cells.remove(cell);
        }
        return this.cells.isEmpty();
    }

    void collect(AABB bounds, @Nullable PowerPort source, @Nullable Sphere previous, List<PowerPort> result) {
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
                bucket.collect(source, previous, result);
            }
            return;
        }
        // 大球查询稀疏的小盒层时，只筛选已有单元，避免为大量空格分配键或逐一测试远端盒子。
        if (volume > 4096 || (volume >= 64 && volume > this.cells.size() * 2.0)) {
            for (var entry : this.cells.entrySet()) {
                RangeCell cell = entry.getKey();
                if (cell.x() >= x0 && cell.x() <= x1 && cell.y() >= y0 && cell.y() <= y1 && cell.z() >= z0 && cell.z() <= z1) {
                    entry.getValue().collect(source, previous, result);
                }
            }
            return;
        }
        for (long x = x0; x <= x1; x++) {
            for (long y = y0; y <= y1; y++) {
                for (long z = z0; z <= z1; z++) {
                    var bucket = this.cells.get(new RangeCell((int) x, (int) y, (int) z));
                    if (bucket != null) {
                        bucket.collect(source, previous, result);
                    }
                }
            }
        }
    }
}
