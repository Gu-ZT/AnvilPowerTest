package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/// 一个端口的三个世界空间体积。传电和供电可独立启用，也可以采用不同形状、尺寸和中心。
///
/// @param body 设备碰撞体积，用于挂接电网和判定受电
/// @param transmission 与其他传电范围建立双向连接的体积，缺省时设备不能桥接电网
/// @param supply 覆盖用电设备的体积，缺省时设备不能向外供电
public record PowerRanges(PowerRange body, @Nullable PowerRange transmission, @Nullable PowerRange supply) {
    /// 校验必要的碰撞体积。
    ///
    /// @param body 设备碰撞体积
    /// @param transmission 可选的传电范围
    /// @param supply 可选的供电范围
    public PowerRanges {
        Objects.requireNonNull(body);
    }

    /// 创建碰撞、传电和供电共用一个体积的端口。
    ///
    /// @param range 公共体积
    /// @return 同时具备传电与供电能力的范围配置
    public static PowerRanges shared(PowerRange range) {
        return new PowerRanges(range, range, range);
    }

    /// 将设备整体平移，保留各范围相对于碰撞中心的偏移。
    ///
    /// @param position 新的碰撞中心
    /// @return 平移后的范围配置
    public PowerRanges at(Vec3 position) {
        if (this.body.center().equals(position)) {
            return this;
        }
        PowerRange moved = this.body.at(position);
        PowerRange next = this.translate(this.transmission, moved);
        PowerRange output = this.supply == this.transmission ? next : this.translate(this.supply, moved);
        return new PowerRanges(moved, next, output);
    }

    private @Nullable PowerRange translate(@Nullable PowerRange range, PowerRange moved) {
        if (range == null) {
            return null;
        }
        if (range == this.body) {
            return moved;
        }
        if (range.center().equals(this.body.center())) {
            return range.at(moved.center());
        }
        Vec3 offset = range.center().subtract(this.body.center());
        return range.at(moved.center().add(offset));
    }

    boolean selfCovered() {
        return this.supply != null && (this.supply.center().equals(this.body.center()) || this.supply.intersects(this.body));
    }

    boolean needsLookup() {
        return this.transmission == null || !this.selfCovered();
    }

    boolean transmissionOnly() {
        return this.transmission != null && this.supply == null;
    }
}
