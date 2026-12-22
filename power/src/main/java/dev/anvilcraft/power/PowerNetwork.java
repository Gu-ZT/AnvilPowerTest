package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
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
        this.rewire(port, this.index.neighbors(port), false);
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
            Set<PowerPort> neighbors = this.index.neighbors(port);
            if (!neighbors.equals(port.neighbors())) {
                this.rewire(port, neighbors, false);
                this.dispatch();
                return;
            }
        }
        Power power = port.power();
        if (!previousPower.equals(power)) {
            GridState state = port.state();
            long generation = state.generation() - previousPower.generation() + power.generation();
            long demand = state.demand() - previousPower.demand() + power.demand();
            this.publish(port.members(), new GridState(state.id(), state.size(), generation, demand));
            this.dispatch();
        }
    }

    void disconnect(PowerPort port) {
        this.index.remove(port);
        this.rewire(port, Set.of(), true);
        this.dispatch();
    }

    private void rewire(PowerPort port, Set<PowerPort> neighbors, boolean removing) {
        // 只在原网与新邻居所在的网内拆分、合并。同一电网可能有多个邻居，按网去重。
        Set<PowerPort> affected = new LinkedHashSet<>(port.members());
        port.replaceNeighbors(neighbors);
        for (PowerPort neighbor : neighbors) {
            if (!affected.contains(neighbor)) {
                affected.addAll(neighbor.members());
            }
        }
        if (removing) {
            affected.remove(port);
            port.assign(PowerGrid.DETACHED, this.notifications);
        } else {
            affected.add(port);
        }
        while (!affected.isEmpty()) {
            this.rebuildComponent(affected);
        }
    }

    private void rebuildComponent(Set<PowerPort> remaining) {
        Set<PowerPort> members = new LinkedHashSet<>();
        ArrayDeque<PowerPort> queue = new ArrayDeque<>();
        PowerPort first = remaining.iterator().next();
        remaining.remove(first);
        queue.add(first);
        long id = first.id();
        long generation = 0;
        long demand = 0;
        while (!queue.isEmpty()) {
            PowerPort port = queue.removeFirst();
            members.add(port);
            id = Math.min(id, port.id());
            generation += port.power().generation();
            demand += port.power().demand();
            for (PowerPort neighbor : port.neighbors()) {
                if (remaining.remove(neighbor)) {
                    queue.addLast(neighbor);
                }
            }
        }
        this.publish(members, new GridState(id, members.size(), generation, demand));
    }

    private void publish(Set<PowerPort> members, GridState state) {
        PowerGrid grid = new PowerGrid(members, state);
        for (PowerPort member : members) {
            member.assign(grid, this.notifications);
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
