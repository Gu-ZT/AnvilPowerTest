package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/// 传电图只决定电网归属。供电区与碰撞体积的单向相交决定有效需求，不能创建传电边。
final class PowerCoverage {
    private final PortIndex supplies = new PortIndex(4);
    // 移动范围常覆盖许多小方块，按区段聚合碰撞体积，避免逐个访问范围内的空单元。
    private final PortIndex bodies = new PortIndex(16);
    private final Set<PowerPort> pending = new LinkedHashSet<>();
    private final Set<PowerPort> distributors = new LinkedHashSet<>();
    private @Nullable PowerPort supplier;

    Set<GridState> at(Vec3 point) {
        Set<GridState> result = new HashSet<>();
        this.supplies.visit(new AABB(point, point), port -> {
            PowerRange range = port.ranges().supply();
            if (range != null && range.contains(point)) {
                result.add(port.state());
            }
        });
        return Set.copyOf(result);
    }

    // 批次只验证最终共存的类型。换形、退出的旧碰撞体积不能与本批引入的新类型相交测试。
    void invalidateBody(PowerPort port) {
        if (port.ranges().needsLookup()) {
            this.pending.add(port);
        }
    }

    void replace(PowerPort port, @Nullable PowerRanges before, @Nullable PowerRanges after) {
        PowerRange oldSupply = before == null ? null : before.supply();
        PowerRange newSupply = after == null ? null : after.supply();
        this.supplies.replace(port, oldSupply, newSupply);
        PowerRange oldBody = lookupBody(before);
        PowerRange newBody = lookupBody(after);
        this.bodies.replace(port, oldBody, newBody);
        if (after != null && (before == null || oldBody != null || newBody != null)) {
            this.pending.add(port);
        }
        PowerRange oldWire = before == null ? null : before.transmission();
        PowerRange newWire = after == null ? null : after.transmission();
        if (oldWire != oldSupply || newWire != newSupply) {
            this.changed(oldWire, newWire, true);
        }
        this.changed(oldSupply, newSupply, false);
    }

    private static @Nullable PowerRange lookupBody(@Nullable PowerRanges ranges) {
        return ranges != null && ranges.needsLookup() ? ranges.body() : null;
    }

    // 同一设备在网间转移时，即使几何相交关系未变，原有供电关系也可能失效。
    void regroup(PowerPort port) {
        PowerRanges ranges = port.ranges();
        if (ranges.transmission() != ranges.supply()) {
            this.changed(ranges.transmission(), null, true);
        }
        this.changed(ranges.supply(), null, false);
        if (ranges.needsLookup()) {
            this.pending.add(port);
        }
    }

    private void changed(@Nullable PowerRange before, @Nullable PowerRange after, boolean wire) {
        if (this.bodies.isEmpty() || Objects.equals(before, after)) {
            return;
        }
        // 小步移动时只访问一次新旧范围的候选；远距离移动时跳过中间的空隙。
        if (before != null && after != null && before.bounds().intersects(after.bounds())) {
            this.visit(before.bounds().minmax(after.bounds()), before, after, wire);
            return;
        }
        if (before != null) {
            this.visit(before.bounds(), before, null, wire);
        }
        if (after != null) {
            this.visit(after.bounds(), after, null, wire);
        }
    }

    private void visit(AABB bounds, PowerRange range, @Nullable PowerRange other, boolean wire) {
        this.bodies.visit(bounds, port -> {
            PowerRanges ranges = port.ranges();
            if ((wire && ranges.transmission() != null) || this.pending.contains(port)) {
                return;
            }
            if (range.intersects(ranges.body()) != (other != null && other.intersects(ranges.body()))) {
                this.pending.add(port);
            }
        });
    }

    void settle(RangeIndex index, GridChanges changes) {
        if (this.pending.isEmpty()) {
            return;
        }
        // 纯供电设备只挂接到传电端口。先确定它们各自的电网，再处理伸出传电范围的负载。
        for (PowerPort port : this.pending) {
            PowerRanges ranges = port.ranges();
            if (port.grid() != PowerGrid.DETACHED && ranges.transmission() == null && ranges.supply() != null) {
                PowerPort anchor = index.anchor(ranges.body());
                PowerGrid next = anchor == null ? isolated(port) : anchor.grid();
                if (next != port.grid()) {
                    changes.assign(port, next);
                    this.distributors.add(port);
                }
            }
        }
        for (PowerPort port : this.distributors) {
            this.changed(port.ranges().supply(), null, false);
        }
        this.distributors.clear();
        for (PowerPort port : this.pending) {
            if (port.grid() != PowerGrid.DETACHED) {
                this.resolve(port, index, changes);
            }
        }
        this.pending.clear();
    }

    private static PowerGrid isolated(PowerPort port) {
        if (port.grid().id == port.id() && port.grid().members.isEmpty()) {
            return port.grid();
        }
        return new PowerGrid(port.id());
    }

    private void resolve(PowerPort port, RangeIndex index, GridChanges changes) {
        PowerRanges ranges = port.ranges();
        if (ranges.selfCovered()) {
            changes.cover(port, true);
            return;
        }
        PowerGrid attached = port.grid();
        if (ranges.transmission() == null && ranges.supply() == null) {
            PowerPort anchor = index.anchor(ranges.body());
            attached = anchor == null ? PowerGrid.DETACHED : anchor.grid();
        }
        PowerPort source = this.findSupplier(ranges.body(), attached);
        if (attached == PowerGrid.DETACHED) {
            attached = source == null ? isolated(port) : source.grid();
        }
        changes.assign(port, attached);
        changes.cover(port, source != null);
    }

    private @Nullable PowerPort findSupplier(PowerRange body, PowerGrid attached) {
        this.supplier = null;
        this.supplies.visit(body.bounds(), port -> {
            if (attached != PowerGrid.DETACHED && port.grid() != attached) {
                return;
            }
            if (this.supplier != null && this.supplier.id() < port.id()) {
                return;
            }
            PowerRange supply = port.ranges().supply();
            if (supply != null && supply.intersects(body)) {
                this.supplier = port;
            }
        });
        PowerPort selected = this.supplier;
        this.supplier = null;
        return selected;
    }
}
