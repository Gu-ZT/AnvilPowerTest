package dev.anvilcraft.powertest;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.entity.BlockEntity;

/// 仅用于同步、不持久化。每个宿主独占一个槽，读者拿到的 GridView 仍是不可变快照。
final class GridAttachment {
    static final StreamCodec<ByteBuf, GridAttachment> STREAM_CODEC = GridView.STREAM_CODEC.map(GridAttachment::new, GridAttachment::view);
    private GridView view;

    GridAttachment(GridView view) {
        this.view = view;
    }

    GridView view() {
        return this.view;
    }

    static void publish(RangeSource source, GridView next) {
        GridAttachment slot = source.getExistingDataOrNull(AnvilPowerTest.GRID_VIEW);
        if (slot == null) {
            if (source instanceof BlockEntity) {
                // 本版方块实体的 getData 首次创建时即排入广播队列，编码在之后的区块广播阶段。
                // setData 会额外标记区块待存盘并更新比较器，纯显示变更不需要这些操作。
                source.getData(AnvilPowerTest.GRID_VIEW).view = next;
            } else {
                // 实体可能立即发包，不能先同步一个空快照。
                source.setData(AnvilPowerTest.GRID_VIEW, new GridAttachment(next));
            }
        } else if (!slot.view.equals(next)) {
            slot.view = next;
            source.syncData(AnvilPowerTest.GRID_VIEW);
        }
    }
}
