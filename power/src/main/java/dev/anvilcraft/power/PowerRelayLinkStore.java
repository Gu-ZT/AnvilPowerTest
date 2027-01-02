package dev.anvilcraft.power;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 维度级显式输电线连接表，维护无向边集合并校验直线距离上限与节点最大度数约束。
public final class PowerRelayLinkStore {
    /// 持久化 MapCodec（供 NeoForge Attachment 使用）。
    public static final MapCodec<PowerRelayLinkStore> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        PowerRelayLink.CODEC.listOf().fieldOf("links").forGetter(PowerRelayLinkStore::allLinks)
    ).apply(instance, PowerRelayLinkStore::new));
    /// 持久化编解码器。
    public static final Codec<PowerRelayLinkStore> CODEC = MAP_CODEC.codec();

    private final Set<PowerRelayLink> links = new LinkedHashSet<>();
    private final Map<BlockPos, Set<BlockPos>> adjacency = new HashMap<>();
    private long revision;

    /// 创建空的显式输电线连接表。
    public PowerRelayLinkStore() {
    }

    private PowerRelayLinkStore(List<PowerRelayLink> saved) {
        for (PowerRelayLink link : saved) {
            this.insertUnchecked(link);
        }
    }

    /// 尝试在两座节点间建立显式输电线，校验距离上限、节点最大连接数与重复边。
    ///
    /// @param from 起点节点坐标
    /// @param to 终点节点坐标
    /// @param fromMaxDistance 起点允许的最大拉线距离
    /// @param toMaxDistance 终点允许的最大拉线距离
    /// @param fromMaxLinks 起点允许的最大连接数
    /// @param toMaxLinks 终点允许的最大连接数
    /// @return 本次连接尝试的结果状态
    public LinkResult connect(
        BlockPos from,
        BlockPos to,
        double fromMaxDistance,
        double toMaxDistance,
        int fromMaxLinks,
        int toMaxLinks
    ) {
        BlockPos a = from.immutable();
        BlockPos b = to.immutable();
        if (a.equals(b)) {
            return LinkResult.SAME_NODE;
        }
        PowerRelayLink link = new PowerRelayLink(a, b);
        if (this.links.contains(link)) {
            return LinkResult.ALREADY_LINKED;
        }
        double limit = Math.min(fromMaxDistance, toMaxDistance);
        if (limit <= 0d || link.distance() > limit) {
            return LinkResult.OUT_OF_RANGE;
        }
        if (this.linkCount(a) >= fromMaxLinks || this.linkCount(b) >= toMaxLinks) {
            return LinkResult.MAX_LINKS_REACHED;
        }
        this.insertUnchecked(link);
        this.revision++;
        return LinkResult.CONNECTED;
    }

    /// 移除两座节点之间的显式输电线。
    ///
    /// @param from 节点 A 坐标
    /// @param to 节点 B 坐标
    /// @return 确实移除了一条已有连接时返回 `true`
    public boolean disconnect(BlockPos from, BlockPos to) {
        if (from.equals(to)) {
            return false;
        }
        PowerRelayLink link = new PowerRelayLink(from, to);
        if (!this.links.remove(link)) {
            return false;
        }
        this.removeAdjacency(link.first(), link.second());
        this.removeAdjacency(link.second(), link.first());
        this.revision++;
        return true;
    }

    /// 移除与指定节点关联的全部显式输电线，返回被移除的连接列表。
    ///
    /// @param pos 待拆除节点坐标
    /// @return 已移除的连接列表
    public List<PowerRelayLink> removeNode(BlockPos pos) {
        Set<BlockPos> neighbors = this.adjacency.remove(pos.immutable());
        if (neighbors == null || neighbors.isEmpty()) {
            return List.of();
        }
        List<PowerRelayLink> removed = new ArrayList<>(neighbors.size());
        for (BlockPos neighbor : neighbors) {
            PowerRelayLink link = new PowerRelayLink(pos, neighbor);
            this.links.remove(link);
            this.removeAdjacency(neighbor, pos);
            removed.add(link);
        }
        this.revision++;
        return Collections.unmodifiableList(removed);
    }

    /// 返回连接表的单调递增变更版本号，供服务端按需向客户端同步输电线。
    ///
    /// @return 当前变更版本号
    public long revision() {
        return this.revision;
    }

    /// 查询节点当前已建立的显式输电线数量。
    ///
    /// @param pos 节点坐标
    /// @return 已连接条数
    public int linkCount(BlockPos pos) {
        Set<BlockPos> neighbors = this.adjacency.get(pos);
        return neighbors == null ? 0 : neighbors.size();
    }

    /// 查询节点的所有直接相连对端坐标。
    ///
    /// @param pos 节点坐标
    /// @return 只读邻接节点集合
    public Set<BlockPos> neighborsOf(BlockPos pos) {
        Set<BlockPos> neighbors = this.adjacency.get(pos);
        return neighbors == null ? Set.of() : Collections.unmodifiableSet(neighbors);
    }

    /// 返回当前全部显式输电线快照。
    ///
    /// @return 不可变连接列表
    public List<PowerRelayLink> allLinks() {
        return List.copyOf(this.links);
    }

    private void insertUnchecked(PowerRelayLink link) {
        if (this.links.add(link)) {
            this.adjacency.computeIfAbsent(link.first(), ignored -> new LinkedHashSet<>()).add(link.second());
            this.adjacency.computeIfAbsent(link.second(), ignored -> new LinkedHashSet<>()).add(link.first());
        }
    }

    private void removeAdjacency(BlockPos owner, BlockPos neighbor) {
        Set<BlockPos> set = this.adjacency.get(owner);
        if (set == null) {
            return;
        }
        set.remove(neighbor);
        if (set.isEmpty()) {
            this.adjacency.remove(owner);
        }
    }

    /// 显式拉线操作结果。
    public enum LinkResult {
        /// 成功建立连接。
        CONNECTED,
        /// 两端指向同一坐标。
        SAME_NODE,
        /// 两端已存在连接。
        ALREADY_LINKED,
        /// 两端间距超出允许拉线距离上限。
        OUT_OF_RANGE,
        /// 至少一端已达到最大连接数上限。
        MAX_LINKS_REACHED
    }
}
