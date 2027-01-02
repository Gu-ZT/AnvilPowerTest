package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// 接入 [PowerNetwork] 的方块实体或实体宿主通用接口。
public interface IPowerNode {
    /// 返回当前节点在电网中的职责分类。
    ///
    /// @return 节点角色
    PowerNodeRole powerNodeRole();

    /// 返回节点当前的碰撞体积、传电范围与供电范围配置。
    ///
    /// @return 节点范围配置
    PowerRanges powerRanges();

    /// 返回节点当前申报的瞬时发电与用电功率。
    ///
    /// @return 瞬时功率申报
    Power powerDeclaration();

    /// 返回该节点连接显式高压输电线的世界空间顶部锚点坐标。
    ///
    /// 默认取 [PowerRanges#body] 几何顶面中心；多方块塔体或高大设施可覆写此方法，
    /// 依据真实最高切片返回精确塔顶中心坐标。
    ///
    /// @return 世界空间输电线起止锚点坐标
    default Vec3 cableAnchorPos() {
        PowerRange body = this.powerRanges().body();
        if (body instanceof OrientedBox box) {
            Vec3 center = box.center();
            return new Vec3(center.x, center.y + box.halfSize().y, center.z);
        }
        Vec3 center = body.center();
        return new Vec3(center.x, body.bounds().maxY, center.z);
    }

    /// 返回该节点向所在电网贡献的蓄电容量（单位：功率刻），非蓄电节点返回 `0`。
    ///
    /// @return 蓄电容量
    default long energyCapacityTicks() {
        return 0L;
    }

    /// 返回该节点允许建立的最大显式输电线连接数，不支持显式拉线的节点返回 `0`。
    ///
    /// @return 最大显式连接数
    default int maxRelayLinks() {
        return 0;
    }

    /// 返回该节点允许拉线的最大直线距离（单位：方块），不支持显式拉线的节点返回 `0`。
    ///
    /// @return 最大直线拉线距离
    default double maxRelayDistance() {
        return 0d;
    }

    /// 返回宿主当前持有的电网端口；未接入时返回 `null`。
    ///
    /// @return 当前电网端口，未接入时为 `null`
    @Nullable
    PowerPort powerPort();

    /// 绑定或清除宿主当前持有的电网端口。
    ///
    /// @param port 新的电网端口；断开时传入 `null`
    void setPowerPort(@Nullable PowerPort port);

    /// 当节点所在电网快照、接入状态或供电覆盖发生变化时触发回调。
    ///
    /// @param port 发生变化的电网端口
    /// @param before 变更前的电网状态
    /// @param after 变更后的电网状态
    default void onPowerStateChanged(PowerPort port, GridState before, GridState after) {
    }
}
