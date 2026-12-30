package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/// 一个服务端世界的电网集合。所有操作都在世界线程完成，元件在自身的游戏刻中执行工作。
///
/// 传电范围重叠时自动并网。其他端口按碰撞体积挂接，只有受供电覆盖的需求参与结算。每次写入先结算受影响的所有端口，再按顺序派发快照变更事件。
public final class PowerNetwork {
    private final RangeIndex index = new RangeIndex();
    private final ArrayDeque<Runnable> notifications = new ArrayDeque<>();
    private final PowerCoverage coverage = new PowerCoverage();
    private final GridChanges changes = new GridChanges();
    private boolean dispatching;
    private long nextId = 1;
    private final RangeTypes types = new RangeTypes();
    @Nullable PowerBatch active;

    /// 创建一个没有端口的独立电网空间。
    public PowerNetwork() {}

    /// 接入一个碰撞、传电和供电共用同一体积的元件。
    ///
    /// @param range 共用范围
    /// @param power 初始功率申报
    /// @param listener 结算后的快照监听器
    /// @return 由宿主持有的端口
    public PowerPort connect(PowerRange range, Power power, PowerNetworkListener listener) {
        return this.connect(PowerRanges.shared(range), power, listener);
    }

    /// 按独立的碰撞、传电、供电范围接入元件。首次回调可能早于本方法返回，应使用回调传入的端口。
    ///
    /// @param ranges 元件的世界空间范围配置
    /// @param power 初始发电和用电功率
    /// @param listener 接收电网快照和本设备入网、受电状态变化
    /// @return 宿主卸载时需要关闭的端口
    public PowerPort connect(PowerRanges ranges, Power power, PowerNetworkListener listener) {
        if (this.active != null) {
            return this.active.connect(ranges, power, listener);
        }
        PowerPort port = this.create(ranges, power, listener);
        this.types.replace(null, ranges);
        this.coverage.replace(port, null, ranges);
        if (ranges.transmission() == null) {
            this.changes.assign(port, new PowerGrid(port.id()));
        } else {
            this.index.insert(port, null);
            this.join(port);
        }
        this.dispatch();
        return port;
    }

    PowerPort create(PowerRanges ranges, Power power, PowerNetworkListener listener) {
        return new PowerPort(this, this.nextId++, ranges, power, listener);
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
        PowerGrid original = batch.changes.keySet().iterator().next().grid();
        if (original != PowerGrid.DETACHED && batch.changes.entrySet().stream()
            .allMatch(entry -> entry.getValue().closing && entry.getKey().grid() == original)) {
            this.removeSubset(original, batch.changes.keySet());
            return;
        }
        this.types.apply(batch);
        Set<PowerGrid> grids = new LinkedHashSet<>();
        var affected = new LinkedHashSet<PowerPort>();
        batch.changes.forEach((port, pending) -> {
            boolean adding = port.grid() == PowerGrid.DETACHED;
            if (!adding && (pending.closing || !port.ranges().body().equals(pending.ranges.body()))) {
                this.coverage.invalidateBody(port);
            }
            PowerRange oldWire = adding ? null : port.ranges().transmission();
            PowerRange newWire = pending.closing ? null : pending.ranges.transmission();
            if (oldWire != null && !oldWire.equals(newWire)) {
                grids.add(port.grid());
                this.index.remove(oldWire, port);
                port.reindex = true;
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
            PowerRanges before = port.grid() == PowerGrid.DETACHED ? null : port.ranges();
            PowerRanges after = pending.closing ? null : pending.ranges;
            if (!Objects.equals(before, after)) {
                this.coverage.replace(port, before, after);
            }
            if (pending.closing) {
                this.changes.assign(port, PowerGrid.DETACHED);
                port.reindex = false;
                return;
            }
            boolean changedRole = before != null && (before.transmission() == null) != (pending.ranges.transmission() == null);
            if (changedRole) {
                this.changes.assign(port, PowerGrid.DETACHED);
            }
            this.changes.update(port, pending.ranges, pending.power);
            if (changedRole) {
                this.coverage.regroup(port);
            }
            if (pending.ranges.transmission() == null) {
                if (port.grid() == PowerGrid.DETACHED) {
                    this.changes.assign(port, new PowerGrid(port.id()));
                }
                port.reindex = false;
            } else if (port.reindex || port.grid() == PowerGrid.DETACHED) {
                port.reindex = true;
                affected.add(port);
            }
        });
        boolean additionsOnly = grids.isEmpty();
        if (!affected.isEmpty() && this.index.insertBatch(affected, grids)) {
            if (additionsOnly && grids.size() == 1) {
                this.bind(affected, grids.iterator().next());
                return;
            }
            this.bind(affected, new PowerGrid(affected.getFirst().id()));
            return;
        }
        for (PowerGrid grid : grids) {
            affected.addAll(grid.members);
        }
        this.rebuild(affected);
    }

    /// 查询传电范围覆盖指定点的电网，包括边界上相切但互不连通的电网。
    ///
    /// @param point 世界坐标
    /// @return 按电网去重的只读快照集合
    public Set<GridState> at(Vec3 point) {
        return this.index.at(point);
    }

    /// 查询供电范围覆盖指定点的电网。点查询包含边界，设备受电另按碰撞体积判定。
    ///
    /// @param point 世界坐标
    /// @return 包含过载和无发电电网的只读快照集合
    public Set<GridState> supplyAt(Vec3 point) {
        return this.coverage.at(point);
    }

    void update(PowerPort port, PowerRanges ranges, Power power) {
        PowerRanges before = port.ranges();
        if ((before.transmission() == null) != (ranges.transmission() == null)) {
            this.batch(batch -> batch.update(port, ranges, power));
            return;
        }
        if (!before.equals(ranges)) {
            this.types.replace(before, ranges);
            this.coverage.replace(port, before, ranges);
        }
        this.changes.update(port, ranges, power);
        PowerRange previous = before.transmission();
        if (previous != null && !previous.equals(ranges.transmission())) {
            this.index.move(port, previous);
            EdgeChange change = this.index.refresh(port, previous);
            if (change == EdgeChange.REBUILD) {
                Set<PowerPort> affected = new LinkedHashSet<>(port.grid().members);
                for (PowerPort neighbor : port.neighbors) {
                    if (!affected.contains(neighbor)) {
                        affected.addAll(neighbor.grid().members);
                    }
                }
                this.rebuild(affected);
            } else if (change == EdgeChange.MERGE) {
                this.join(port);
            }
        }
        this.dispatch();
    }

    // 原分量不会拆分，保留最大成员集合，只改写较小分量的端口指针。
    private void join(PowerPort port) {
        Set<PowerGrid> grids = new LinkedHashSet<>();
        PowerGrid target = port.grid();
        if (target != PowerGrid.DETACHED) {
            grids.add(target);
        }
        for (PowerPort other : port.neighbors) {
            PowerGrid grid = other.grid();
            if (grids.add(grid) && grid.members.size() > target.members.size()) {
                target = grid;
            }
        }
        if (target == PowerGrid.DETACHED) {
            target = new PowerGrid(port.id());
        }
        for (PowerGrid grid : grids) {
            if (grid != target) {
                this.bind(List.copyOf(grid.members), target);
            }
        }
        this.changes.assign(port, target);
    }

    private void bind(Collection<PowerPort> members, PowerGrid grid) {
        for (PowerPort port : members) {
            if (port.grid() != PowerGrid.DETACHED && port.grid() != grid) {
                this.coverage.regroup(port);
            }
            this.changes.assign(port, grid);
        }
    }

    void disconnect(PowerPort port) {
        this.removeSubset(port.grid(), List.of(port));
        this.dispatch();
    }

    private void removeSubset(PowerGrid grid, Collection<PowerPort> removed) {
        boolean connected = true;
        boolean replaceId = false;
        boolean bulk = removed.size() >= 8 && removed.size() >= grid.members.size() / 128;
        if (bulk) {
            for (PowerPort port : removed) {
                port.reindex = true;
            }
        }
        for (PowerPort port : removed) {
            this.types.replace(port.ranges(), null);
            this.coverage.replace(port, port.ranges(), null);
            if (port.ranges().transmission() != null) {
                this.index.remove(port.range(), port);
                replaceId = replaceId || port.id() == grid.id;
                if (bulk) {
                    port.neighbors.discard();
                } else {
                    // 逐个验证后立即解绑，避免同批删除的两个桥互相充当永久替代路径。
                    if (connected && !port.canRemove()) {
                        connected = false;
                    }
                    port.unlink();
                }
            }
            this.changes.assign(port, PowerGrid.DETACHED);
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
            this.rebuild(List.copyOf(grid.members));
        } else if (replaceId) {
            grid.id = grid.members.stream().mapToLong(PowerPort::id).min().orElseThrow();
        }
    }

    private void rebuild(Collection<PowerPort> remaining) {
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
        PowerGrid grid = new PowerGrid(first.id());
        ArrayDeque<PowerPort> queue = new ArrayDeque<>();
        first.pendingSearch = false;
        queue.add(first);
        while (!queue.isEmpty()) {
            PowerPort port = queue.removeFirst();
            if (port.grid() != PowerGrid.DETACHED) {
                this.coverage.regroup(port);
            }
            this.changes.assign(port, grid);
            for (int i = 0; i < port.neighbors.size(); i++) {
                PowerPort neighbor = port.neighbors.get(i);
                if (neighbor.pendingSearch) {
                    neighbor.pendingSearch = false;
                    queue.addLast(neighbor);
                }
            }
        }
    }

    private void dispatch() {
        this.coverage.settle(this.index, this.changes);
        this.changes.publish(this.notifications);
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
