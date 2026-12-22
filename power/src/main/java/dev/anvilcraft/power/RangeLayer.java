package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// 同一层中所有形状的轴向半径都不超过单元边长的一半。只扩张查询，不重复存储形状。
final class RangeLayer {
    private final double side;
    private final Map<RangeCell, List<PowerPort>> cells = new HashMap<>();

    RangeLayer(double side) {
        this.side = side;
    }

    void add(RangeCell cell, PowerPort port) {
        this.cells.computeIfAbsent(cell, key -> new ArrayList<>()).add(port);
    }

    boolean remove(RangeCell cell, PowerPort port) {
        var bucket = this.cells.get(cell);
        bucket.remove(port);
        if (bucket.isEmpty()) {
            this.cells.remove(cell);
        }
        return this.cells.isEmpty();
    }

    void collect(AABB bounds, @Nullable PowerPort source, List<PowerPort> result) {
        double half = this.side / 2;
        int x0 = RangeCell.cell(bounds.minX - half, this.side);
        int y0 = RangeCell.cell(bounds.minY - half, this.side);
        int z0 = RangeCell.cell(bounds.minZ - half, this.side);
        int x1 = RangeCell.cell(bounds.maxX + half, this.side);
        int y1 = RangeCell.cell(bounds.maxY + half, this.side);
        int z1 = RangeCell.cell(bounds.maxZ + half, this.side);
        // 超大查询只访问已分配的桶，避免遍历大量空单元，计数不用 int 连乘。
        double volume = (1d + x1 - x0) * (1d + y1 - y0) * (1d + z1 - z0);
        if (volume > 4096 || !Double.isFinite(this.side)) {
            for (var bucket : this.cells.values()) {
                append(bucket, source, result);
            }
            return;
        }
        for (long x = x0; x <= x1; x++) {
            for (long y = y0; y <= y1; y++) {
                for (long z = z0; z <= z1; z++) {
                    var bucket = this.cells.get(new RangeCell((int) x, (int) y, (int) z));
                    if (bucket != null) {
                        append(bucket, source, result);
                    }
                }
            }
        }
    }

    // 直接在桶内做窄阶段检测，只写入相交端口。密集运动时不再复制、清空大量未命中的候选。
    private static void append(List<PowerPort> bucket, @Nullable PowerPort source, List<PowerPort> result) {
        if (source == null) {
            result.addAll(bucket);
            return;
        }
        PowerRange range = source.range();
        for (int i = 0; i < bucket.size(); i++) {
            PowerPort other = bucket.get(i);
            if (other != source && range.intersects(other.range())) {
                result.add(other);
            }
        }
    }
}
