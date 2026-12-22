package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/// 以 16 格为单元的空间索引。跨越大量单元的范围单独保存，避免为一个大球分配数百万个桶。
final class RangeIndex {
    private final Map<RangeCell, Set<PowerPort>> buckets = new HashMap<>();
    private final Set<PowerPort> largePorts = new LinkedHashSet<>();
    private final Set<PowerPort> allPorts = new LinkedHashSet<>();

    void add(PowerPort port) {
        this.allPorts.add(port);
        this.insertIntoRegion(port, RangeRegion.of(port.range().bounds()));
    }

    void move(PowerPort port, PowerRange previous) {
        RangeRegion before = RangeRegion.of(previous.bounds());
        RangeRegion after = RangeRegion.of(port.range().bounds());
        if (!before.equals(after)) {
            this.removeFromRegion(port, before);
            this.insertIntoRegion(port, after);
        }
    }

    void remove(PowerPort port) {
        this.removeFromRegion(port, RangeRegion.of(port.range().bounds()));
        this.allPorts.remove(port);
    }

    private void insertIntoRegion(PowerPort port, RangeRegion region) {
        if (region.isLarge()) {
            this.largePorts.add(port);
        } else {
            region.visit(cell -> this.buckets.computeIfAbsent(cell, ignored -> new LinkedHashSet<>()).add(port));
        }
    }

    private void removeFromRegion(PowerPort port, RangeRegion region) {
        if (region.isLarge()) {
            this.largePorts.remove(port);
        } else {
            region.visit(cell -> {
                Set<PowerPort> bucket = this.buckets.get(cell);
                bucket.remove(port);
                if (bucket.isEmpty()) {
                    this.buckets.remove(cell);
                }
            });
        }
    }

    Set<PowerPort> neighbors(PowerPort port) {
        RangeRegion region = RangeRegion.of(port.range().bounds());
        Set<PowerPort> candidates = new LinkedHashSet<>();
        if (region.isLarge()) {
            candidates.addAll(this.allPorts);
        } else {
            candidates.addAll(this.largePorts);
            region.visit(cell -> candidates.addAll(this.buckets.getOrDefault(cell, Set.of())));
        }
        candidates.remove(port);
        candidates.removeIf(other -> !port.range().intersects(other.range()));
        return candidates;
    }

    Set<GridState> at(Vec3 point) {
        Set<PowerPort> candidates = new HashSet<>(this.largePorts);
        candidates.addAll(this.buckets.getOrDefault(RangeCell.of(point.x, point.y, point.z), Set.of()));
        Set<GridState> result = new HashSet<>();
        for (PowerPort port : candidates) {
            if (port.range().contains(point)) {
                result.add(port.state());
            }
        }
        return Set.copyOf(result);
    }
}
