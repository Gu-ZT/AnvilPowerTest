package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/// 一个服务端世界的电网集合。所有操作都在世界线程完成，元件在自身的游戏刻中执行工作。
///
/// 端口的范围重叠时自动并网。每次写入先结算受影响的所有端口，再按顺序派发快照变更事件。
public final class PowerNetwork {
    private final RangeIndex index = new RangeIndex();
    private final ArrayDeque<Runnable> notifications = new ArrayDeque<>();
    private boolean dispatching;
    private long nextId = 1;
    final RangeTypes types = new RangeTypes();
    @Nullable PowerBatch active;

    /// 创建一个没有端口的独立电网空间。
    public PowerNetwork() {}

    /// 接入一个元件并结算所在电网。首次回调可能早于本方法返回，应使用回调传入的端口。
    ///
    /// @param range 元件在世界坐标中的接入范围
    /// @param power 初始发电和用电功率
    /// @param listener 接收该端口的电网快照变更
    /// @return 由宿主持有、在卸载时关闭的端口
    public PowerPort connect(PowerRange range, Power power, PowerNetworkListener listener) {
        if (this.active != null) {
            return this.active.connect(range, power, listener);
        }
        PowerPort port = this.create(range, power, listener);
        this.types.replace(null, range);
        this.index.insert(port, null);
        this.join(port, Power.IDLE);
        this.dispatch();
        return port;
    }

    PowerPort create(PowerRange range, Power power, PowerNetworkListener listener) {
        return new PowerPort(this, this.nextId++, range, power, listener);
    }

    /// 显式合并同一世界线程的写入，包括宿主在回调中直接调用的本网络端口操作。
    /// 读取仍为提交前的状态。正常返回后一次结算并派发最终差异；回调抛出时丢弃暂存写入。
    /// 不支持嵌套。提交后的监听器异常不会回滚已经发布的状态。
    ///
    /// @param writer 在其生命周期内使用批量写入器的同步回调
    /// @throws IllegalStateException 已经在收集本网络的批量写入
    public void batch(Consumer<PowerBatch> writer) {
        if (this.active != null) {
            throw new IllegalStateException("不能嵌套电网批次");
        }
        PowerBatch batch = new PowerBatch(this);
        this.active = batch;
        try {
            writer.accept(batch);
        } finally {
            this.active = null;
        }
        this.commit(batch);
        this.dispatch();
    }

    private void commit(PowerBatch batch) {
        if (batch.changes.isEmpty()) {
            return;
        }
        if (batch.changes.entrySet().stream().allMatch(entry -> {
            PowerPort port = entry.getKey();
            PendingPort pending = entry.getValue();
            return !pending.closing && port.grid() != PowerGrid.DETACHED && port.range().equals(pending.range);
        })) {
            this.commitPower(batch);
            return;
        }
        // 同网的纯拆除批次只需处理最终保留的边。整网退出时直接丢弃双向邻接表。
        PowerGrid original = batch.changes.keySet().iterator().next().grid();
        if (batch.changes.size() < original.members.size() && batch.changes.entrySet().stream()
            .allMatch(entry -> entry.getValue().closing && entry.getKey().grid() == original)) {
            this.removeSubset(original, batch.changes.keySet());
            return;
        }
        this.types.apply(batch);
        Set<PowerGrid> grids = new LinkedHashSet<>();
        var affected = new LinkedHashSet<PowerPort>();
        batch.changes.forEach((port, pending) -> {
            boolean adding = port.grid() == PowerGrid.DETACHED;
            port.reindex = adding || pending.closing || !port.range().equals(pending.range);
            if (!adding) {
                grids.add(port.grid());
                if (port.reindex) {
                    this.index.remove(port.range(), port);
                }
            }
        });
        // 整个分量同时移出时可以丢弃两侧邻接表，否则只解绑变动端口的旧边。
        for (PowerGrid grid : grids) {
            boolean whole = grid.members.stream().allMatch(member -> member.reindex);
            for (PowerPort member : grid.members) {
                if (whole) {
                    member.neighbors.forgetAll();
                } else if (member.reindex) {
                    member.unlink();
                }
            }
        }
        batch.changes.forEach((port, pending) -> {
            if (pending.closing) {
                port.assign(PowerGrid.DETACHED, this.notifications);
                port.reindex = false;
            } else {
                port.apply(pending);
                affected.add(port);
            }
        });
        boolean additionsOnly = grids.isEmpty();
        if (this.index.insertBatch(affected, grids)) {
            if (additionsOnly && grids.size() == 1) {
                this.extend(grids.iterator().next(), affected);
                return;
            }
            this.publishConnected(affected);
            return;
        }
        for (PowerGrid grid : grids) {
            for (PowerPort port : grid.members) {
                if (port.grid() != PowerGrid.DETACHED) {
                    affected.add(port);
                }
            }
        }
        this.rebuild(affected);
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
            EdgeChange change = this.index.refresh(port, previousRange);
            if (change == EdgeChange.REBUILD) {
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
            if (change == EdgeChange.MERGE) {
                this.join(port, previousPower);
                this.dispatch();
                return;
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
        this.removeSubset(port.grid(), List.of(port));
        this.dispatch();
    }

    private void removeSubset(PowerGrid grid, Collection<PowerPort> removed) {
        long id = grid.state.id();
        long generation = grid.state.generation();
        long demand = grid.state.demand();
        boolean connected = true;
        boolean replaceId = false;
        // 只移除极小一部分时，邻域内的证明比遍历整个成员集合更合适。
        boolean bulk = removed.size() >= 8 && removed.size() >= grid.members.size() / 128;
        if (bulk) {
            for (PowerPort port : removed) {
                port.reindex = true;
            }
        }
        for (PowerPort port : removed) {
            this.index.remove(port.range(), port);
            this.types.replace(port.range(), null);
            grid.remove(port);
            replaceId = replaceId || port.id() == id;
            generation -= port.power().generation();
            demand -= port.power().demand();
            if (bulk) {
                port.neighbors.discard();
            } else {
                // 逐个作证后立即解绑，避免同批删除的两个桥互相充当永久替代路径。
                if (connected && !port.canRemove()) {
                    connected = false;
                }
                port.unlink();
            }
            port.assign(PowerGrid.DETACHED, this.notifications);
        }
        if (bulk) {
            for (PowerPort port : removed) {
                port.reindex = false;
            }
            connected = PowerPort.spans(grid.members);
        }
        if (grid.members.isEmpty()) {
            return;
        }
        if (!connected) {
            this.rebuild(grid.members);
            return;
        }
        if (replaceId) {
            id = grid.members.stream().mapToLong(PowerPort::id).min().orElseThrow();
        }
        grid.publish(new GridState(id, grid.members.size(), generation, demand), this.notifications);
    }

    // 旧网没有删边，且每个新端口均已由索引证明可沿先前端口到达这个唯一的旧网。
    private void extend(PowerGrid grid, Set<PowerPort> additions) {
        GridState before = grid.state;
        long generation = before.generation();
        long demand = before.demand();
        for (PowerPort port : additions) {
            generation += port.power().generation();
            demand += port.power().demand();
        }
        grid.publish(new GridState(before.id(), before.size() + additions.size(), generation, demand), this.notifications);
        for (PowerPort port : additions) {
            grid.add(port, this.notifications);
        }
    }

    private void publishConnected(Set<PowerPort> members) {
        long id = Long.MAX_VALUE;
        long generation = 0;
        long demand = 0;
        for (PowerPort port : members) {
            id = Math.min(id, port.id());
            generation += port.power().generation();
            demand += port.power().demand();
        }
        PowerGrid grid = new PowerGrid(new GridState(id, members.size(), generation, demand), members);
        for (PowerPort port : members) {
            grid.assignMember(port, this.notifications);
        }
    }

    private void rebuild(Set<PowerPort> remaining) {
        for (PowerPort port : remaining) {
            port.pendingSearch = true;
        }
        for (PowerPort port : remaining) {
            if (port.pendingSearch) {
                this.rebuildComponent(port);
            }
        }
    }

    private void rebuildComponent(PowerPort first) {
        Set<PowerPort> members = new LinkedHashSet<>();
        ArrayDeque<PowerPort> queue = new ArrayDeque<>();
        first.pendingSearch = false;
        queue.add(first);
        while (!queue.isEmpty()) {
            PowerPort port = queue.removeFirst();
            members.add(port);
            for (int i = 0; i < port.neighbors.size(); i++) {
                PowerPort neighbor = port.neighbors.get(i);
                if (neighbor.pendingSearch) {
                    neighbor.pendingSearch = false;
                    queue.addLast(neighbor);
                }
            }
        }
        this.publishConnected(members);
    }

    private void commitPower(PowerBatch batch) {
        var states = new LinkedHashMap<PowerGrid, GridState>();
        batch.changes.forEach((port, pending) -> {
            GridState state = states.getOrDefault(port.grid(), port.state());
            long generation = state.generation() - port.power().generation() + pending.power.generation();
            long demand = state.demand() - port.power().demand() + pending.power.demand();
            states.put(port.grid(), new GridState(state.id(), state.size(), generation, demand));
            port.apply(pending);
        });
        states.forEach((grid, state) -> grid.publish(state, this.notifications));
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
