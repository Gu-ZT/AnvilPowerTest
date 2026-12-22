package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// 一个服务端世界的电网集合。所有操作都在世界线程完成，元件在自身的游戏刻中执行工作。
///
/// 端口的范围重叠时自动并网。每次写入先结算受影响的所有端口，再按顺序派发快照变更事件。
public final class PowerNetwork {
    private final RangeIndex index = new RangeIndex();
    private final ArrayDeque<Runnable> notifications = new ArrayDeque<>();
    private boolean dispatching;
    private long nextId = 1;

    /// 创建一个没有端口的独立电网空间。
    public PowerNetwork() {}

    /// 接入一个元件并结算所在电网。首次回调可能早于本方法返回，应使用回调传入的端口。
    ///
    /// @param range 元件在世界坐标中的接入范围
    /// @param power 初始发电和用电功率
    /// @param listener 接收该端口的电网快照变更
    /// @return 由宿主持有、在卸载时关闭的端口
    public PowerPort connect(PowerRange range, Power power, PowerNetworkListener listener) {
        PowerPort port = new PowerPort(this, this.nextId++, range, power, listener);
        this.index.add(port);
        this.index.refresh(port);
        this.join(port, Power.IDLE);
        this.dispatch();
        return port;
    }

    /// 查询覆盖指定点的电网，包括边界上相切但互不连通的电网。
    ///
    /// @param point 世界坐标
    /// @return 按电网去重的只读快照集合；没有命中时为空
    public Set<GridState> at(Vec3 point) {
        return this.index.at(point);
    }

    void onPortUpdated(PowerPort port, PowerRange previousRange, Power previousPower) {
        if (!port.range().equals(previousRange)) {
            this.index.move(port, previousRange);
            if (!this.index.refresh(port)) {
                Set<PowerPort> affected = new LinkedHashSet<>(port.grid().members);
                for (PowerPort neighbor : port.neighbors) {
                    if (!affected.contains(neighbor)) {
                        affected.addAll(neighbor.grid().members);
                    }
                }
                this.rebuild(affected);
                this.dispatch();
                return;
            }
            for (PowerPort other : port.neighbors) {
                if (other.grid() != port.grid()) {
                    this.join(port, previousPower);
                    this.dispatch();
                    return;
                }
            }
        }
        Power power = port.power();
        if (!previousPower.equals(power)) {
            GridState state = port.state();
            long generation = state.generation() - previousPower.generation() + power.generation();
            long demand = state.demand() - previousPower.demand() + power.demand();
            port.grid().publish(new GridState(state.id(), state.size(), generation, demand), this.notifications);
            this.dispatch();
        }
    }

    // 此路径已证明原分量不拆分。保留最大的成员集合，只改写较小分量的端口指针。
    private void join(PowerPort port, Power previous) {
        Set<PowerGrid> grids = new LinkedHashSet<>();
        boolean adding = port.grid() == PowerGrid.DETACHED;
        if (!adding) {
            grids.add(port.grid());
        }
        for (PowerPort other : port.neighbors) {
            grids.add(other.grid());
        }
        long id = port.id();
        int size = adding ? 1 : 0;
        long generation = (long) port.power().generation() - previous.generation();
        long demand = (long) port.power().demand() - previous.demand();
        PowerGrid target = PowerGrid.DETACHED;
        for (PowerGrid grid : grids) {
            id = Math.min(id, grid.state.id());
            size += grid.state.size();
            generation += grid.state.generation();
            demand += grid.state.demand();
            if (grid.state.size() > target.state.size()) {
                target = grid;
            }
        }
        GridState next = new GridState(id, size, generation, demand);
        if (target == PowerGrid.DETACHED) {
            target = new PowerGrid(next);
        } else {
            target.publish(next, this.notifications);
        }
        for (PowerGrid grid : grids) {
            if (grid != target) {
                for (PowerPort other : grid.members) {
                    target.add(other, this.notifications);
                }
            }
        }
        if (adding) {
            target.add(port, this.notifications);
        }
    }

    void disconnect(PowerPort port) {
        PowerGrid grid = port.grid();
        this.index.remove(port.range(), port);
        grid.remove(port);
        boolean connected = port.canRemove();
        port.replaceNeighbors(List.of());
        port.assign(PowerGrid.DETACHED, this.notifications);
        if (!grid.members.isEmpty()) {
            if (connected) {
                GridState old = grid.state;
                long id = old.id();
                if (id == port.id()) {
                    id = grid.members.stream().mapToLong(PowerPort::id).min().orElseThrow();
                }
                grid.publish(new GridState(id, grid.members.size(), old.generation() - port.power().generation(),
                    old.demand() - port.power().demand()), this.notifications);
            } else {
                this.rebuild(grid.members);
            }
        }
        this.dispatch();
    }

    private void rebuild(Set<PowerPort> remaining) {
        while (!remaining.isEmpty()) {
            this.rebuildComponent(remaining);
        }
    }

    private void rebuildComponent(Set<PowerPort> remaining) {
        PowerGrid grid = new PowerGrid(GridState.DISCONNECTED);
        ArrayDeque<PowerPort> queue = new ArrayDeque<>();
        PowerPort first = remaining.iterator().next();
        remaining.remove(first);
        queue.add(first);
        long id = first.id();
        long generation = 0;
        long demand = 0;
        while (!queue.isEmpty()) {
            PowerPort port = queue.removeFirst();
            grid.members.add(port);
            id = Math.min(id, port.id());
            generation += port.power().generation();
            demand += port.power().demand();
            for (PowerPort neighbor : port.neighbors) {
                if (remaining.remove(neighbor)) {
                    queue.addLast(neighbor);
                }
            }
        }
        grid.state = new GridState(id, grid.members.size(), generation, demand);
        for (PowerPort member : grid.members) {
            grid.add(member, this.notifications);
        }
    }

    private void dispatch() {
        if (this.dispatching) {
            return;
        }
        this.dispatching = true;
        try {
            while (!this.notifications.isEmpty()) {
                this.notifications.removeFirst().run();
            }
        } finally {
            this.notifications.clear();
            this.dispatching = false;
        }
    }
}
