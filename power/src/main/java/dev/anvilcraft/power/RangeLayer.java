package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 同一层中所有形状的轴向半径都不超过单元边长的一半。只扩张查询，不重复存储形状。
final class RangeLayer extends RangeCells<RangeBucket> {
    RangeLayer(double side) {
        super(side);
    }

    // 单层球网：半径均不超过单元边长的一半，中心相隔两格及以上不可能严格相交。
    // 先确定非空桶，再按提交顺序只与之前的端口连边。邻桶列表在本次构建后立即释放。
    void prepareCells(Set<PowerPort> ports) {
        for (PowerPort port : ports) {
            this.cells.computeIfAbsent(RangeCell.of(port.range().center(), this.side), ignored -> new RangeBucket());
        }
    }

    void insertSphere(PowerPort port, Map<RangeCell, List<RangeBucket>> nearby, List<PowerPort> hits) {
        RangeCell cell = RangeCell.of(port.range().center(), this.side);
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
        this.visit(bounds, bucket -> bucket.collect(source, previous, result));
    }
}
