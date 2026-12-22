package dev.anvilcraft.power;

import java.util.LinkedHashSet;
import java.util.Queue;
import java.util.Set;

/// 在同一分量内共享成员与最新状态；已经发布的快照本身不可变。
final class PowerGrid {
    static final PowerGrid DETACHED = new PowerGrid(GridState.DISCONNECTED);
    final Set<PowerPort> members;
    private final Set<PowerPort> detailed = new LinkedHashSet<>();
    GridState state;

    PowerGrid(GridState state) {
        this(state, new LinkedHashSet<>());
    }

    PowerGrid(GridState state, Set<PowerPort> members) {
        this.members = members;
        this.state = state;
    }

    void add(PowerPort port, Queue<Runnable> notifications) {
        this.members.add(port);
        this.assignMember(port, notifications);
    }

    void assignMember(PowerPort port, Queue<Runnable> notifications) {
        if (!port.displayOnly()) {
            this.detailed.add(port);
        }
        port.assign(this, notifications);
    }

    void remove(PowerPort port) {
        this.members.remove(port);
        this.detailed.remove(port);
    }

    void publish(GridState next, Queue<Runnable> notifications) {
        GridState before = this.state;
        if (before.equals(next)) {
            return;
        }
        this.state = next;
        Set<PowerPort> targets = displayChanged(before, next) ? this.members : this.detailed;
        for (PowerPort port : targets) {
            port.notifyChange(before, next, notifications);
        }
    }

    static boolean displayChanged(GridState before, GridState after) {
        return before.id() != after.id() || before.working() != after.working()
            || (before.generation() == 0) != (after.generation() == 0);
    }
}
