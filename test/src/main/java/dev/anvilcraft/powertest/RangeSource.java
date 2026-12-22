package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.network.util.BoolAndInt;
import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.PowerRange;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/// 提供方块或实体的可视范围，并通过 AnvilLib 的同步附件发布显示状态。
public interface RangeSource extends IAttachmentHolder {
    long sourceId();

    PowerRange displayRange(float partialTick);

    /// 由方块或实体类型决定，不占用额外的网络同步字段。
    boolean isLinkRelay();

    default GridView view() {
        return this.getData(AnvilPowerTest.GRID_VIEW);
    }

    default void publish(GridState grid, boolean lit, int orientation) {
        // 熄灭不代表缺电，例如没有负载的独立中继，或接入正常电网但关闭的发电机。
        GridView next = new GridView(grid.id(), grid.balance() < 0, new BoolAndInt(lit, orientation));
        if (!next.equals(this.getExistingDataOrNull(AnvilPowerTest.GRID_VIEW))) {
            this.setData(AnvilPowerTest.GRID_VIEW, next);
        }
    }
}
