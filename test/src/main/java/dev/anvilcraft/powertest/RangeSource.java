package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.network.util.BoolAndInt;
import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.PowerRange;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/** 方块和实体共用的跟踪数据。移动由实体插值处理，不随坐标变化重发电网信息。 */
public interface RangeSource extends IAttachmentHolder {
    PowerRange displayRange(float partialTick);

    default View view() {
        return getData(AnvilPowerTest.VIEW);
    }

    default void publish(GridState grid, boolean lit, int orientation) {
        // 熄灭不代表缺电，例如没有负载的独立中继，或接入正常电网但关闭的发电机。
        View next = new View(grid.id(), grid.balance() < 0, new BoolAndInt(lit, orientation));
        if (!next.equals(getExistingDataOrNull(AnvilPowerTest.VIEW))) {
            setData(AnvilPowerTest.VIEW, next);
        }
    }

    record View(long gridId, boolean deficit, BoolAndInt state) {
        public boolean lit() {
            return state.bool();
        }

        public int orientation() {
            return state.integer();
        }

        static final View EMPTY = new View(0, false, new BoolAndInt(false, 0));
        static final StreamCodec<ByteBuf, View> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, View::gridId,
            ByteBufCodecs.BOOL, View::deficit,
            BoolAndInt.STREAM_CODEC, View::state, View::new);
    }
}
