package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** 每个服务端世界持有一个实例。所有写入均在世界线程同步结算，网络不调度元件。 */
public final class PowerNetwork {
    private static final Grid DETACHED = new Grid(Set.of(), GridState.DISCONNECTED);
    private final RangeIndex index = new RangeIndex();
    private final ArrayDeque<Runnable> notifications = new ArrayDeque<>();
    private boolean dispatching;
    private long nextId = 1;

    /** 接入、断开及电网快照变化时通知。回调可再次提交变更，后续通知按提交顺序排队。 */
    @FunctionalInterface
    public interface Listener {
        void changed(Port port, GridState before, GridState after);
    }

    /** 首次通知也传入端口，避免依赖尚未返回的连接结果。 */
    public Port connect(PowerRange range, Power power, Listener listener) {
        Port port = new Port(range, power, listener);
        index.add(port);
        rewire(port, index.neighbors(port), false);
        dispatch();
        return port;
    }

    /** 查询覆盖该点的电网。仅相切的范围在边界上可同时命中。 */
    public Set<GridState> at(Vec3 point) {
        return index.at(point);
    }

    /** 端口的对象身份在移动和换网时保持不变。宿主卸载或切换世界时必须关闭端口。 */
    public final class Port implements AutoCloseable {
        private final long id = nextId++;
        private final Listener listener;
        private Set<Port> neighbors = new LinkedHashSet<>();
        private Grid grid = DETACHED;
        private PowerRange range;
        private Power power;

        private Port(PowerRange range, Power power, Listener listener) {
            this.range = Objects.requireNonNull(range);
            this.power = Objects.requireNonNull(power);
            this.listener = Objects.requireNonNull(listener);
        }

        public long id() {
            return id;
        }

        public Vec3 position() {
            return range.center();
        }

        public PowerRange range() {
            return range;
        }

        public Power power() {
            return power;
        }

        public GridState state() {
            return grid.state;
        }

        public void moveTo(Vec3 position) {
            update(position.equals(position()) ? range : range.at(position), power);
        }

        public void setPower(Power power) {
            update(range, power);
        }

        /** 同时提交范围和功率，避免先移动再改功率造成短暂过载。 */
        public void update(PowerRange nextRange, Power nextPower) {
            if (grid == DETACHED) {
                throw new IllegalStateException("端口已关闭");
            }
            Objects.requireNonNull(nextRange);
            Objects.requireNonNull(nextPower);
            if (!range.equals(nextRange)) {
                index.move(this, nextRange);
                range = nextRange;
                Set<Port> adjacent = index.neighbors(this);
                if (!adjacent.equals(neighbors)) {
                    power = nextPower;
                    rewire(this, adjacent, false);
                    dispatch();
                    return;
                }
            }
            if (!power.equals(nextPower)) {
                GridState old = state();
                long generation = old.generation() - power.generation() + nextPower.generation();
                long demand = old.demand() - power.demand() + nextPower.demand();
                power = nextPower;
                publish(grid.members, new GridState(old.id(), old.size(), generation, demand));
                dispatch();
            }
        }

        @Override
        public void close() {
            if (grid != DETACHED) {
                index.remove(this);
                rewire(this, Set.of(), true);
                dispatch();
            }
        }

        private void assign(Grid next) {
            GridState before = state();
            grid = next;
            if (!before.equals(next.state)) {
                notifications.addLast(() -> listener.changed(this, before, next.state));
            }
        }
    }

    private void rewire(Port port, Set<Port> adjacent, boolean removing) {
        // 只在原网与新邻居所在的网内拆分、合并。同一电网可能有多个邻居，按网去重。
        Set<Port> affected = new LinkedHashSet<>(port.grid.members);
        for (Port old : port.neighbors) {
            old.neighbors.remove(port);
        }
        port.neighbors = adjacent;
        for (Port neighbor : adjacent) {
            neighbor.neighbors.add(port);
            if (!affected.contains(neighbor)) {
                affected.addAll(neighbor.grid.members);
            }
        }
        if (removing) {
            affected.remove(port);
            port.assign(DETACHED);
        } else {
            affected.add(port);
        }
        while (!affected.isEmpty()) {
            rebuildComponent(affected);
        }
    }

    private void rebuildComponent(Set<Port> remaining) {
        Set<Port> members = new LinkedHashSet<>();
        ArrayDeque<Port> queue = new ArrayDeque<>();
        Port first = remaining.iterator().next();
        remaining.remove(first);
        queue.add(first);
        long id = first.id;
        long generation = 0;
        long demand = 0;
        while (!queue.isEmpty()) {
            Port port = queue.removeFirst();
            members.add(port);
            id = Math.min(id, port.id);
            generation += port.power.generation();
            demand += port.power.demand();
            for (Port neighbor : port.neighbors) {
                if (remaining.remove(neighbor)) {
                    queue.addLast(neighbor);
                }
            }
        }
        publish(members, new GridState(id, members.size(), generation, demand));
    }

    private void publish(Set<Port> members, GridState state) {
        Grid grid = new Grid(members, state);
        for (Port member : members) {
            member.assign(grid);
        }
    }

    private void dispatch() {
        if (dispatching) {
            return;
        }
        dispatching = true;
        try {
            while (!notifications.isEmpty()) {
                notifications.removeFirst().run();
            }
        } finally {
            notifications.clear();
            dispatching = false;
        }
    }

    private record Grid(Set<Port> members, GridState state) {
    }
}
