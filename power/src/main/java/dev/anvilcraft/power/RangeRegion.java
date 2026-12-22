package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;

import java.util.function.Consumer;

/// 范围外包盒覆盖的索引单元区间，包含两端。
record RangeRegion(RangeCell min, RangeCell max) {
    private static final int MAX_CELLS = 4096;

    static RangeRegion of(AABB box) {
        return new RangeRegion(RangeCell.of(box.minX, box.minY, box.minZ), RangeCell.of(box.maxX, box.maxY, box.maxZ));
    }

    boolean isLarge() {
        double width = 1d + this.max.x() - this.min.x();
        double height = 1d + this.max.y() - this.min.y();
        double depth = 1d + this.max.z() - this.min.z();
        return width * height * depth > MAX_CELLS;
    }

    void visit(Consumer<RangeCell> visitor) {
        // 用 long 遍历，避免上界为 Integer.MAX_VALUE 时自增溢出。
        for (long x = this.min.x(); x <= this.max.x(); x++) {
            for (long y = this.min.y(); y <= this.max.y(); y++) {
                for (long z = this.min.z(); z <= this.max.z(); z++) {
                    visitor.accept(new RangeCell((int) x, (int) y, (int) z));
                }
            }
        }
    }
}
