package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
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
    private Set<PowerPort> neighbors = new LinkedHashSet<>();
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
        return this.grid.state();
    }

    /// 平移范围，保持形状、朝向和功率不变。
    ///
    /// @param position 新中心的世界坐标
    /// @throws IllegalStateException 端口已关闭
    /// @throws IllegalArgumentException 新中心不是有效的有限坐标
    public void moveTo(Vec3 position) {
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
        this.update(this.range, power);
    }

    /// 一次提交范围和功率，只发布最终结算结果，避免中间状态触发短暂的过载通知。
    ///
    /// @param range 新的接入范围，可同时改变中心、形状和朝向
    /// @param power 与新范围一起生效的功率
    /// @throws IllegalStateException 端口已关闭
    public void update(PowerRange range, Power power) {
        if (this.grid == PowerGrid.DETACHED) {
            throw new IllegalStateException("端口已关闭");
        }
        Objects.requireNonNull(range);
        Objects.requireNonNull(power);
        PowerRange previousRange = this.range;
        Power previousPower = this.power;
        this.range = range;
        this.power = power;
        this.network.onPortUpdated(this, previousRange, previousPower);
    }

    /// 断开端口并结算受影响的电网。重复关闭没有副作用；重新接入需创建新端口。
    @Override
    public void close() {
        if (this.grid != PowerGrid.DETACHED) {
            this.network.disconnect(this);
        }
    }

    Set<PowerPort> members() {
        return this.grid.members();
    }

    Set<PowerPort> neighbors() {
        return this.neighbors;
    }

    void replaceNeighbors(Set<PowerPort> neighbors) {
        for (PowerPort previous : this.neighbors) {
            previous.neighbors.remove(this);
        }
        this.neighbors = neighbors;
        for (PowerPort neighbor : neighbors) {
            neighbor.neighbors.add(this);
        }
    }

    void assign(PowerGrid grid, Queue<Runnable> notifications) {
        GridState before = this.state();
        this.grid = grid;
        if (!before.equals(grid.state())) {
            notifications.add(() -> this.listener.onGridChanged(this, before, grid.state()));
        }
    }
}
