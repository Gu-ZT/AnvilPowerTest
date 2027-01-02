package dev.anvilcraft.power;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;

import java.util.Objects;

/// 两座电力节点之间的一条显式无向输电线连接，自动按坐标字典序规范端点顺序。
///
/// @param first 字典序较小的端点坐标
/// @param second 字典序较大的端点坐标
public record PowerRelayLink(BlockPos first, BlockPos second) {
    /// 持久化编解码器。
    public static final Codec<PowerRelayLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        BlockPos.CODEC.fieldOf("first").forGetter(PowerRelayLink::first),
        BlockPos.CODEC.fieldOf("second").forGetter(PowerRelayLink::second)
    ).apply(instance, PowerRelayLink::new));

    /// 网络流编解码器。
    public static final StreamCodec<ByteBuf, PowerRelayLink> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC,
        PowerRelayLink::first,
        BlockPos.STREAM_CODEC,
        PowerRelayLink::second,
        PowerRelayLink::new
    );

    /// 规范化端点顺序，确保 `(a, b)` 与 `(b, a)` 相等且禁止自环。
    public PowerRelayLink {
        Objects.requireNonNull(first);
        Objects.requireNonNull(second);
        BlockPos a = first.immutable();
        BlockPos b = second.immutable();
        if (a.equals(b)) {
            throw new IllegalArgumentException("输电线不能连接到自身坐标: " + a);
        }
        if (comparePos(a, b) <= 0) {
            first = a;
            second = b;
        } else {
            first = b;
            second = a;
        }
    }

    /// 计算两座节点中心点之间的欧氏距离。
    ///
    /// @return 节点间直线距离
    public double distance() {
        return Math.sqrt(this.first.distSqr(this.second));
    }

    /// 判断本条输电线是否包含指定节点坐标。
    ///
    /// @param pos 待查询坐标
    /// @return 匹配任一端点时返回 `true`
    public boolean connects(BlockPos pos) {
        return this.first.equals(pos) || this.second.equals(pos);
    }

    /// 返回与给定端点相对的另一端坐标。
    ///
    /// @param pos 已知端点坐标
    /// @return 对端坐标
    /// @throws IllegalArgumentException 当给定坐标不是本条输电线的端点时抛出
    public BlockPos other(BlockPos pos) {
        if (this.first.equals(pos)) {
            return this.second;
        }
        if (this.second.equals(pos)) {
            return this.first;
        }
        throw new IllegalArgumentException("坐标不在输电线端点中: " + pos);
    }

    private static int comparePos(BlockPos a, BlockPos b) {
        int cmp = Integer.compare(a.getX(), b.getX());
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(a.getY(), b.getY());
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(a.getZ(), b.getZ());
    }
}
