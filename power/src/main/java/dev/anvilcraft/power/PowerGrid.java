package dev.anvilcraft.power;

import java.util.LinkedHashSet;
import java.util.Queue;
import java.util.Set;

/// 传电连通分量与挂接端口共享同一份结算。只有传电端口参与拆网搜索。
final class PowerGrid {
    static final PowerGrid DETACHED = new PowerGrid(0);
    final Set<PowerPort> members = new LinkedHashSet<>();
    private final Set<PowerPort> terminals = new LinkedHashSet<>();
    private final Set<PowerPort> detailed = new LinkedHashSet<>();
    GridState state = GridState.DISCONNECTED;
    long id;
    private long generation;
    private long demand;
    private int transmissionOnly;

    PowerGrid(long id) {
        this.id = id;
    }

    void add(PowerPort port) {
        if (port.ranges().transmission() != null) {
            this.members.add(port);
            this.id = Math.min(this.id, port.id());
        } else {
            this.terminals.add(port);
        }
        if (!port.displayOnly()) {
            this.detailed.add(port);
        }
        this.adjust(port, 1);
    }

    void remove(PowerPort port) {
        if (port.ranges().transmission() != null) {
            this.members.remove(port);
        } else {
            this.terminals.remove(port);
        }
        this.detailed.remove(port);
        this.adjust(port, -1);
    }

    void adjust(PowerPort port, int sign) {
        this.generation += sign * port.power().generation();
        if (port.covered()) {
            this.demand += sign * port.power().demand();
        }
        if (port.ranges().transmissionOnly()) {
            this.transmissionOnly += sign;
        }
    }

    void publish(Queue<Runnable> notifications) {
        GridState before = this.state;
        int size = this.members.size() + this.terminals.size();
        if (size == 0) {
            return;
        }
        this.state = new GridState(this.id, size, this.generation, this.demand, this.transmissionOnly > 0);
        if (displayChanged(before, this.state)) {
            publishTo(this.members, before, notifications);
            publishTo(this.terminals, before, notifications);
        } else if (!before.equals(this.state)) {
            publishTo(this.detailed, before, notifications);
        }
    }

    private static void publishTo(Set<PowerPort> ports, GridState before, Queue<Runnable> notifications) {
        for (PowerPort port : ports) {
            // 换网和覆盖变化的端口需要各自的旧快照，统一在所有电网发布后处理。
            if (port.previous == null) {
                port.notifyChange(before, false, notifications);
            }
        }
    }

    static boolean displayChanged(GridState before, GridState after) {
        return before.id() != after.id() || before.working() != after.working() || before.splitRanges() != after.splitRanges()
            || (before.generation() == 0) != (after.generation() == 0);
    }
}
