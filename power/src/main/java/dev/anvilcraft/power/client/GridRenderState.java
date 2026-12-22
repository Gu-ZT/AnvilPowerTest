package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;

import java.util.List;

/// 单个电网在本帧中的可见几何和颜色，不持有实体或可变的跨帧缓存。
record GridRenderState(RangeMesh mesh, List<LineSegment> links, int rgb, int stripeRgb) {}
