package dev.anvilcraft.power;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/// 服务端向客户端同步的单条显式高压输电线渲染快照，包含两端坐标、精确顶部锚点、电网编号与通电状态。
///
/// @param first 起点节点主控坐标
/// @param second 终点节点主控坐标
/// @param startAnchor 起点世界空间顶部锚点坐标
/// @param endAnchor 终点世界空间顶部锚点坐标
/// @param gridId 所属电网编号；未并网时为 `0`
/// @param energized 线路当前是否处于有效通电状态
public record PowerLinkSnapshot(
    BlockPos first,
    BlockPos second,
    Vec3 startAnchor,
    Vec3 endAnchor,
    long gridId,
    boolean energized
) {
    private static final StreamCodec<ByteBuf, Vec3> VEC3_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE,
        Vec3::x,
        ByteBufCodecs.DOUBLE,
        Vec3::y,
        ByteBufCodecs.DOUBLE,
        Vec3::z,
        Vec3::new
    );

    /// 网络流编解码器。
    public static final StreamCodec<ByteBuf, PowerLinkSnapshot> STREAM_CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC,
        PowerLinkSnapshot::first,
        BlockPos.STREAM_CODEC,
        PowerLinkSnapshot::second,
        VEC3_CODEC,
        PowerLinkSnapshot::startAnchor,
        VEC3_CODEC,
        PowerLinkSnapshot::endAnchor,
        ByteBufCodecs.VAR_LONG,
        PowerLinkSnapshot::gridId,
        ByteBufCodecs.BOOL,
        PowerLinkSnapshot::energized,
        PowerLinkSnapshot::new
    );

    /// 返回对应的无序节点对。
    ///
    /// @return 输电线节点对
    public PowerRelayLink toLink() {
        return new PowerRelayLink(this.first, this.second);
    }

    /// 返回连接两端精确顶部锚点的世界空间直线段。
    ///
    /// @return 直线段几何
    public LineSegment toSegment() {
        return new LineSegment(this.startAnchor, this.endAnchor);
    }
}
