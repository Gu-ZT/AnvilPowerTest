package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.network.util.BoolAndInt;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/// 方块和实体共用的显示快照。位置由原版实体追踪同步，服务端只发送电网和设备状态。
public record GridView(long gridId, boolean deficit, BoolAndInt state) {
    static final GridView EMPTY = new GridView(0, false, new BoolAndInt(false, 0));
    static final StreamCodec<ByteBuf, GridView> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_LONG, GridView::gridId,
        ByteBufCodecs.BOOL, GridView::deficit,
        BoolAndInt.STREAM_CODEC, GridView::state,
        GridView::new
    );

    public boolean lit() {
        return this.state.bool();
    }

    public int orientation() {
        return this.state.integer();
    }
}
