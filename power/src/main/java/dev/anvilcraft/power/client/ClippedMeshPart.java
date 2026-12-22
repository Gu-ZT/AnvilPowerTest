package dev.anvilcraft.power.client;

import java.util.List;

/// 单个范围在上一帧被哪些邻居裁剪，以及裁剪后的可见面和线段。
record ClippedMeshPart(RangeSolid owner, List<RangeSolid> neighbors, RangeMesh visible) {}
