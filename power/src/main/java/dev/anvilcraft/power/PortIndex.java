package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/// 只保存单向覆盖关系的候选。一个设备的供电区与碰撞体积可以位于不同的单元和尺寸层。
final class PortIndex {
    private final Map<Double, RangeCells<Set<PowerPort>>> layers = new HashMap<>();
    private final int minimumSide;

    PortIndex(int minimumSide) {
        this.minimumSide = minimumSide;
    }

    private double side(PowerRange range) {
        return Math.max(this.minimumSide, RangeIndex.side(range));
    }

    void replace(PowerPort port, @Nullable PowerRange before, @Nullable PowerRange after) {
        if (before == after) {
            return;
        }
        if (before != null) {
            double side = this.side(before);
            RangeCell cell = RangeCell.of(before.center(), side);
            if (after != null && side == this.side(after) && cell.equals(RangeCell.of(after.center(), side))) {
                return;
            }
            var layer = this.layers.get(side);
            var bucket = layer.cells.get(cell);
            bucket.remove(port);
            if (bucket.isEmpty()) {
                layer.cells.remove(cell);
                if (layer.cells.isEmpty()) {
                    this.layers.remove(side);
                }
            }
        }
        if (after != null) {
            double side = this.side(after);
            var layer = this.layers.computeIfAbsent(side, RangeCells::new);
            layer.cells.computeIfAbsent(RangeCell.of(after.center(), side), ignored -> new HashSet<>()).add(port);
        }
    }

    boolean isEmpty() {
        return this.layers.isEmpty();
    }

    void visit(AABB bounds, Consumer<PowerPort> visitor) {
        for (var layer : this.layers.values()) {
            layer.visit(bounds, bucket -> bucket.forEach(visitor));
        }
    }
}
