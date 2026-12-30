package dev.anvilcraft.power;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;

/// 记录一次写入前的网号、功率和覆盖状态，避免把拆并网中的临时状态发给宿主。
final class GridChanges {
    private final Set<PowerGrid> grids = new LinkedHashSet<>();
    private final Set<PowerPort> ports = new LinkedHashSet<>();

    private void remember(PowerPort port) {
        if (this.ports.add(port)) {
            port.previous = port.state();
            port.previousCoverage = port.covered();
            port.previousConnection = port.connected();
        }
    }

    void assign(PowerPort port, PowerGrid next) {
        PowerGrid old = port.grid();
        if (old == next) {
            return;
        }
        this.remember(port);
        if (old != PowerGrid.DETACHED) {
            old.remove(port);
            this.grids.add(old);
        }
        port.assign(next);
        if (next == PowerGrid.DETACHED) {
            port.setCovered(false);
        } else {
            next.add(port);
            this.grids.add(next);
        }
    }

    void update(PowerPort port, PowerRanges ranges, Power power) {
        PowerGrid grid = port.grid();
        // 偏心供电区可能没有覆盖设备本体，启停供电时只有入网状态发生变化。
        if (grid != PowerGrid.DETACHED && ranges.transmission() == null && (port.ranges().supply() == null) != (ranges.supply() == null)) {
            this.remember(port);
        }
        boolean changed = !power.equals(port.power()) || port.ranges().transmissionOnly() != ranges.transmissionOnly();
        if (changed && grid != PowerGrid.DETACHED) {
            this.grids.add(grid);
            grid.adjust(port, -1);
            port.apply(ranges, power);
            grid.adjust(port, 1);
        } else {
            port.apply(ranges, power);
        }
    }

    void cover(PowerPort port, boolean covered) {
        if (covered != port.covered()) {
            this.remember(port);
            PowerGrid grid = port.grid();
            this.grids.add(grid);
            grid.adjust(port, -1);
            port.setCovered(covered);
            grid.adjust(port, 1);
        }
    }

    void publish(Queue<Runnable> notifications) {
        for (PowerGrid grid : this.grids) {
            grid.publish(notifications);
        }
        for (PowerPort port : this.ports) {
            boolean changed = port.previousCoverage != port.covered() || port.previousConnection != port.connected();
            port.notifyChange(Objects.requireNonNull(port.previous), changed, notifications);
            port.previous = null;
        }
        this.grids.clear();
        this.ports.clear();
    }
}
