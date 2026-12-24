package dev.anvilcraft.powertest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/// 巡检相机的目标位置。只在服务端主线程上请求加载，不在区块执行器上等待，也不强制实体模拟。
///
/// @param position 目标世界坐标
public record SurveyDestination(Vec3 position) {
    static final TicketType SURVEY = new TicketType(20L, TicketType.FLAG_LOADING);
    private static final int RADIUS = 1;

    /// 每刻轮询一次，全部目标区块就绪时返回 `true`，随后可在同一刻传送；无人继续轮询时加载票自行过期。
    ///
    /// @param level 服务端世界
    /// @return 目标区块及其邻接范围全部就绪时返回 `true`
    public boolean prepare(ServerLevel level) {
        var chunks = level.getChunkSource();
        ChunkPos center = ChunkPos.containing(BlockPos.containing(this.position));
        chunks.addTicketWithRadius(SURVEY, center, RADIUS);
        // hasChunk 只检查票等级，不代表 FULL 数据已经就绪。跨区块边界的流体查询还会读取邻块。
        for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
            for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
                if (chunks.getChunkNow(x, z) == null) {
                    return false;
                }
            }
        }
        level.setData(AnvilPowerTest.SURVEY_START, level.getServer().getTickCount());
        return true;
    }
}
