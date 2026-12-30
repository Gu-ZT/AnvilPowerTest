package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.network.util.BoolAndInt;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/// 方块和实体共用的显示快照。位置由原版实体追踪同步，服务端只发送电网和设备状态。
///
/// @param gridId 所属电网编号
/// @param deficit 电网是否处于缺电状态
/// @param splitRanges 是否分层显示传电范围与供电范围
/// @param localSupply 输电塔是否开启局部供电
/// @param state 打包后的点亮标记与朝向索引
public record GridView(long gridId, boolean deficit, boolean splitRanges, boolean localSupply, BoolAndInt state) {
    static final GridView EMPTY = new GridView(0, false, false, false, new BoolAndInt(false, 0));
    static final StreamCodec<ByteBuf, GridView> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_LONG, GridView::gridId,
        ByteBufCodecs.BOOL, GridView::deficit,
        ByteBufCodecs.BOOL, GridView::splitRanges,
        ByteBufCodecs.BOOL, GridView::localSupply,
        BoolAndInt.STREAM_CODEC, GridView::state,
        GridView::new
    );

    /// 返回设备当前是否处于点亮工作状态。
    ///
    /// @return 设备点亮时返回 `true`
    public boolean lit() {
        return this.state.bool();
    }

    /// 返回设备的姿态朝向索引。
    ///
    /// @return 姿态索引
    public int orientation() {
        return this.state.integer();
    }
}
