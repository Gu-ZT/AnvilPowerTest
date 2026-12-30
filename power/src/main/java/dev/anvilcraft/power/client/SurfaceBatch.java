package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;

import java.util.List;

/// 叶序与范围列表均不可变，下一帧即使重排也不会改变已经提取的帧。
record SurfaceBatch(SurfaceOrder order, List<PowerRange> ranges, int rgb, boolean deficit, boolean transmission, int supplyCount) {
    SurfaceBatch(SurfaceOrder order, List<PowerRange> ranges, int rgb, boolean deficit) {
        this(order, ranges, rgb, deficit, false, 0);
    }
}
