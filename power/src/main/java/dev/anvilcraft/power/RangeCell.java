package dev.anvilcraft.power;

/// 空间索引的单元坐标，负坐标同样向下取整。
record RangeCell(int x, int y, int z) {
    private static final int SIDE = 16;

    static RangeCell of(double x, double y, double z) {
        return new RangeCell((int) Math.floor(x / SIDE), (int) Math.floor(y / SIDE), (int) Math.floor(z / SIDE));
    }
}
