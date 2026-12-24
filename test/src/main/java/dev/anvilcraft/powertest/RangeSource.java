package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.network.util.BoolAndInt;
import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.PowerRange;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/// 提供方块或实体的可视范围，并通过 AnvilLib 的同步附件发布显示状态。
public interface RangeSource extends IAttachmentHolder {
    /// 返回客户端帧内用于标识当前显示源的唯一编号。
    ///
    /// @return 显示源编号
    long sourceId();

    /// 计算当前渲染插值时刻对应的可视电网范围。
    ///
    /// @param partialTick 当前帧在游戏刻内的插值比例
    /// @return 用于渲染的电网范围
    PowerRange displayRange(float partialTick);

    /// 判断当前显示源是否参与连线中继三角化；由方块或实体类型决定，不占用额外的网络同步字段。
    ///
    /// @return 为连线中继时返回 `true`
    boolean isLinkRelay();

    /// 读取当前附件中保存的显示快照。
    ///
    /// @return 最新同步的显示快照
    default GridView view() {
        return this.getData(AnvilPowerTest.GRID_VIEW).view();
    }

    /// 根据最新电网状态、点亮标记和朝向更新显示快照并同步到客户端。
    ///
    /// @param grid 当前所属电网快照
    /// @param lit 设备是否处于工作点亮状态
    /// @param orientation 设备姿态朝向索引
    default void publish(GridState grid, boolean lit, int orientation) {
        // 熄灭不代表缺电，例如没有负载的独立中继，或接入正常电网但关闭的发电机。
        GridView next = new GridView(grid.id(), grid.balance() < 0, new BoolAndInt(lit, orientation));
        GridAttachment.publish(this, next);
    }
}
