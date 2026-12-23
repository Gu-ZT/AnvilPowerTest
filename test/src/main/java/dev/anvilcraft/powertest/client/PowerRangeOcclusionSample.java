package dev.anvilcraft.powertest.client;

import net.minecraft.world.phys.AABB;

/// 可复用的范围遮挡采样结果；只保存不可变几何和帧号，不持有世界引用。
record PowerRangeOcclusionSample(AABB bounds, boolean occluded, long frame) {
    boolean matches(AABB current, long now, long lifetime) {
        return this.frame + lifetime >= now && this.bounds.equals(current);
    }
}
