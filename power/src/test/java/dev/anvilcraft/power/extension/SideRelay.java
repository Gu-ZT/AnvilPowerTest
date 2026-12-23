package dev.anvilcraft.power.extension;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.RangeIntersections;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/// 模拟第三方的偏心中继，接线端点距左侧面仅半格。只使用库的公开 API。
///
/// @param center 接线端点，不是外包盒中心
public record SideRelay(Vec3 center) implements PowerRange {
    static {
        RangeIntersections.register(SideRelay.class, Sphere.class, (relay, ball) -> relay.body().intersects(ball));
        RangeIntersections.register(SideRelay.class, OrientedBox.class, (relay, box) -> relay.body().intersects(box));
        RangeIntersections.register(SideRelay.class, SideRelay.class, (a, b) -> a.body().intersects(b.body()));
    }

    /// 获取相对于端点偏向东侧的实体几何。
    ///
    /// @return 世界坐标下的盒体
    public OrientedBox body() {
        return new OrientedBox(this.center.add(1.5, 0, 0), new Vec3(2, 1, 1), new Quaterniond());
    }

    /// 获取包含整个偏心范围的外包盒。
    ///
    /// @return 盒体外包盒
    @Override
    public AABB bounds() {
        return this.body().bounds();
    }

    /// 将接线端点移到新位置。
    ///
    /// @param center 新端点
    /// @return 平移后的中继
    @Override
    public SideRelay at(Vec3 center) {
        return new SideRelay(center);
    }

    /// 检查点是否在偏心范围内。
    ///
    /// @param point 要检查的世界坐标
    /// @return 在范围内或边界上时为 `true`
    @Override
    public boolean contains(Vec3 point) {
        return this.body().contains(point);
    }
}
