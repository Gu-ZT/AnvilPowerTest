package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** 以 16 格为单元的空间索引。跨越大量单元的范围单独保存，避免为一个大球分配数百万个桶。 */
final class RangeIndex {
    private final Map<Cell, Set<PowerNetwork.Port>> buckets = new HashMap<>();
    private final Set<PowerNetwork.Port> large = new LinkedHashSet<>();
    private final Set<PowerNetwork.Port> all = new LinkedHashSet<>();

    void add(PowerNetwork.Port port) {
        all.add(port);
        insert(port, Region.of(port.range().bounds()));
    }

    void move(PowerNetwork.Port port, PowerRange next) {
        Region before = Region.of(port.range().bounds());
        Region after = Region.of(next.bounds());
        if (!before.equals(after)) {
            erase(port, before);
            insert(port, after);
        }
    }

    void remove(PowerNetwork.Port port) {
        erase(port, Region.of(port.range().bounds()));
        all.remove(port);
    }

    private void insert(PowerNetwork.Port port, Region region) {
        if (region.large()) {
            large.add(port);
        } else {
            region.visit(cell -> buckets.computeIfAbsent(cell, ignored -> new LinkedHashSet<>()).add(port));
        }
    }

    private void erase(PowerNetwork.Port port, Region region) {
        if (region.large()) {
            large.remove(port);
        } else {
            region.visit(cell -> {
                Set<PowerNetwork.Port> bucket = buckets.get(cell);
                bucket.remove(port);
                if (bucket.isEmpty()) {
                    buckets.remove(cell);
                }
            });
        }
    }

    Set<PowerNetwork.Port> neighbors(PowerNetwork.Port port) {
        Region region = Region.of(port.range().bounds());
        Set<PowerNetwork.Port> candidates = new LinkedHashSet<>();
        if (region.large()) {
            candidates.addAll(all);
        } else {
            candidates.addAll(large);
            region.visit(cell -> candidates.addAll(buckets.getOrDefault(cell, Set.of())));
        }
        candidates.remove(port);
        candidates.removeIf(other -> !port.range().intersects(other.range()));
        return candidates;
    }

    Set<GridState> at(Vec3 point) {
        Set<PowerNetwork.Port> candidates = new HashSet<>(large);
        candidates.addAll(buckets.getOrDefault(Cell.of(point.x, point.y, point.z), Set.of()));
        Set<GridState> result = new HashSet<>();
        for (PowerNetwork.Port port : candidates) {
            if (port.range().contains(point)) {
                result.add(port.state());
            }
        }
        return Set.copyOf(result);
    }

    private record Cell(int x, int y, int z) {
        static Cell of(double x, double y, double z) {
            return new Cell((int) Math.floor(x / 16), (int) Math.floor(y / 16), (int) Math.floor(z / 16));
        }
    }

    private record Region(Cell min, Cell max) {
        static Region of(AABB box) {
            return new Region(Cell.of(box.minX, box.minY, box.minZ), Cell.of(box.maxX, box.maxY, box.maxZ));
        }

        boolean large() {
            return (1d + max.x - min.x) * (1d + max.y - min.y) * (1d + max.z - min.z) > 4096;
        }

        void visit(Consumer<Cell> visitor) {
            for (long x = min.x; x <= max.x; x++) {
                for (long y = min.y; y <= max.y; y++) {
                    for (long z = min.z; z <= max.z; z++) {
                        visitor.accept(new Cell((int) x, (int) y, (int) z));
                    }
                }
            }
        }
    }
}
