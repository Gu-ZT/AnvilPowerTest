package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

/// 分层索引中存放中心的唯一单元。极端坐标饱和到两端，后续仍做精确相交测试。
record RangeCell(int x, int y, int z) {
    static RangeCell of(Vec3 center, double side) {
        return new RangeCell(cell(center.x, side), cell(center.y, side), cell(center.z, side));
    }

    static int cell(double coordinate, double side) {
        return (int) Math.floor(coordinate / side);
    }
}
