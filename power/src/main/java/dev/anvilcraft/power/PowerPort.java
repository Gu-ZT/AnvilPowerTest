package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;

/// 通过 [PowerNetwork#connect] 创建的元件端口。移动或换网不改变端口身份。
///
/// 方块或实体应在世界线程中更新端口，卸载、移除或切换世界时调用 [#close()]。
public final class PowerPort implements AutoCloseable {
    private final PowerNetwork network;
    private final long id;
    private final PowerNetworkListener listener;
    final AdjacentPorts neighbors = new AdjacentPorts();
    int bucketSlot = -1;
    boolean pendingSearch;
    boolean reindex;
    private boolean adjacent;
    private boolean touching;
    private PowerGrid grid = PowerGrid.DETACHED;
    private PowerRange range;
    private Power power;

    PowerPort(PowerNetwork network, long id, PowerRange range, Power power, PowerNetworkListener listener) {
        this.network = network;
        this.id = id;
        this.range = Objects.requireNonNull(range);
        this.power = Objects.requireNonNull(power);
        this.listener = Objects.requireNonNull(listener);
    }

    /// 获取端口编号。
    ///
    /// @return 在所属 [PowerNetwork] 内唯一的接入编号，不作为存档标识
    public long id() {
        return this.id;
    }

    /// 获取端口的位置。
    ///
    /// @return 当前范围中心的世界坐标
    public Vec3 position() {
        return this.range.center();
    }

    /// 获取参与连通判定的范围。
    ///
    /// @return 元件最近一次提交的不可变接入范围
    public PowerRange range() {
        return this.range;
    }

    /// 获取本端口的功率申报。
    ///
    /// @return 元件最近一次申报的瞬时功率，不是全网合计值
    public Power power() {
        return this.power;
    }

    /// 获取最近一次结算结果。
    ///
    /// @return 当前电网的最新快照，端口关闭后为 [GridState#DISCONNECTED]
    public GridState state() {
        return this.grid.state;
    }

    /// 平移范围，保持形状、朝向和功率不变。
    ///
    /// @param position 新中心的世界坐标
    /// @throws IllegalStateException 端口已关闭
    /// @throws IllegalArgumentException 新中心不是有效的有限坐标
    public void moveTo(Vec3 position) {
        if (this.network.active != null) {
            this.network.active.moveTo(this, position);
            return;
        }
        PowerRange next = this.range;
        if (!position.equals(this.position())) {
            next = this.range.at(position);
        }
        this.update(next, this.power);
    }

    /// 只调整本端口的功率，不重新检测范围相交。
    ///
    /// @param power 新的发电和用电功率
    /// @throws IllegalStateException 端口已关闭
    public void setPower(Power power) {
        if (this.network.active != null) {
            this.network.active.setPower(this, power);
            return;
        }
        this.update(this.range, power);
    }

    /// 一次提交范围和功率，只发布最终结算结果，避免中间状态触发短暂的过载通知。
    ///
    /// @param range 新的接入范围，可同时改变中心、形状和朝向
    /// @param power 与新范围一起生效的功率
    /// @throws IllegalStateException 端口已关闭
    public void update(PowerRange range, Power power) {
        if (this.network.active != null) {
            this.network.active.update(this, range, power);
            return;
        }
        if (this.grid == PowerGrid.DETACHED) {
            throw new IllegalStateException("端口已关闭");
        }
        Objects.requireNonNull(range);
        Objects.requireNonNull(power);
        if (this.range.getClass() != range.getClass()) {
            this.network.types.replace(this.range, range);
        }
        PowerRange previousRange = this.range;
        Power previousPower = this.power;
        this.range = range;
        this.power = power;
        this.network.onPortUpdated(this, previousRange, previousPower);
    }

    /// 断开端口并结算受影响的电网。重复关闭没有副作用；重新接入需创建新端口。
    @Override
    public void close() {
        if (this.network.active != null) {
            this.network.active.disconnect(this);
        } else if (this.grid != PowerGrid.DETACHED) {
            this.network.disconnect(this);
        }
    }

    void apply(PendingPort pending) {
        this.range = pending.range;
        this.power = pending.power;
    }

    boolean ownedBy(PowerNetwork owner) {
        return owner == this.network;
    }

    PowerGrid grid() {
        return this.grid;
    }

    boolean displayOnly() {
        return this.listener instanceof DisplayListener;
    }

    // changes 是原邻居与当前邻居的对称差；先完成全部增删，再在最终图上证明删边不会拆网。
    EdgeChange applyChanges(List<PowerPort> changes) {
        EdgeChange change = EdgeChange.LOCAL;
        for (PowerPort other : changes) {
            if (this.range.intersects(other.range)) {
                AdjacentPorts.link(this, other);
                if (other.grid != this.grid) {
                    change = EdgeChange.MERGE;
                }
            } else {
                this.neighbors.cut(this.neighbors.indexOf(other));
            }
        }
        for (PowerPort other : changes) {
            if (!this.range.intersects(other.range) && !this.hasCommonNeighbor(other)) {
                return EdgeChange.REBUILD;
            }
        }
        return change;
    }

    // 其余端口之间的边没有变化，因此只需检查一条中转边。未找到证据时仍走分量搜索。
    private boolean hasCommonNeighbor(PowerPort other) {
        for (PowerPort neighbor : this.neighbors) {
            if (neighbor.range.intersects(other.range)) {
                return true;
            }
        }
        return false;
    }

    // 仅在一次同步更新内使用两个标记。删去的每条边若仍有一个公共邻居，就有替代路径。
    EdgeChange replaceNeighbors(List<PowerPort> next) {
        for (PowerPort other : next) {
            other.touching = true;
        }
        EdgeChange change = EdgeChange.LOCAL;
        for (int i = this.neighbors.size() - 1; i >= 0; i--) {
            PowerPort other = this.neighbors.get(i);
            if (other.touching) {
                other.adjacent = true;
            } else {
                this.neighbors.cut(i);
                if (change != EdgeChange.REBUILD && !other.hasWitness()) {
                    change = EdgeChange.REBUILD;
                }
            }
        }
        for (PowerPort other : next) {
            if (!other.adjacent) {
                AdjacentPorts.link(this, other);
                if (change == EdgeChange.LOCAL && other.grid != this.grid) {
                    change = EdgeChange.MERGE;
                }
            }
            other.touching = false;
            other.adjacent = false;
        }
        return change;
    }

    // 从最近邻的星形子图向外扩张。只沿确实存在、且不经过待移除端口的边作证。
    // 任意选择第一个邻居会频繁把密集网格的另一侧误判为需要完整搜索。
    boolean canRemove() {
        if (this.neighbors.size() < 2) {
            return true;
        }
        PowerPort first = this.neighbors.getFirst();
        double distance = first.position().distanceToSqr(this.position());
        for (PowerPort other : this.neighbors) {
            double d = other.position().distanceToSqr(this.position());
            if (d < distance) {
                distance = d;
                first = other;
            }
        }
        for (PowerPort port : first.neighbors) {
            port.touching = true;
        }
        first.touching = true;
        this.touching = false;
        int remaining = this.neighbors.size();
        int previous;
        do {
            previous = remaining;
            remaining = 0;
            for (PowerPort other : this.neighbors) {
                if (!other.touching) {
                    other.touching = other.hasWitness();
                    if (!other.touching) {
                        remaining++;
                    }
                }
            }
        } while (remaining != 0 && remaining < previous);
        for (PowerPort other : this.neighbors) {
            other.touching = false;
        }
        for (PowerPort port : first.neighbors) {
            port.touching = false;
        }
        return remaining == 0;
    }

    void unlink() {
        while (!this.neighbors.isEmpty()) {
            this.neighbors.cut(this.neighbors.size() - 1);
        }
    }

    // 只在所有离网端口已经解绑后运行。每次标记都能沿真实边回到同一起点，故全标记是充分条件。
    // 接入一个新支点时同时覆盖它的一跳邻域。对稀疏链和真正的拆网，限制尝试次数并交给完整搜索。
    static boolean spans(Set<PowerPort> members) {
        int reached = 0;
        for (int pass = 0; pass < 3 && reached < members.size(); pass++) {
            int before = reached;
            for (PowerPort port : members) {
                if (!port.touching && (reached == 0 || port.hasWitness())) {
                    port.touching = true;
                    reached++;
                    for (PowerPort other : port.neighbors) {
                        if (!other.touching) {
                            other.touching = true;
                            reached++;
                        }
                    }
                }
            }
            if (before == reached) {
                break;
            }
        }
        for (PowerPort port : members) {
            port.touching = false;
        }
        return reached == members.size();
    }

    private boolean hasWitness() {
        for (PowerPort neighbor : this.neighbors) {
            if (neighbor.touching) {
                return true;
            }
        }
        return false;
    }

    void assign(PowerGrid grid, Queue<Runnable> notifications) {
        GridState before = this.state();
        this.grid = grid;
        GridState after = grid.state;
        if (!before.equals(after)) {
            this.notifyChange(before, after, notifications);
        }
    }

    void notifyChange(GridState before, GridState after, Queue<Runnable> notifications) {
        if (!this.displayOnly() || PowerGrid.displayChanged(before, after)) {
            notifications.add(() -> this.listener.onGridChanged(this, before, after));
        }
    }
}
