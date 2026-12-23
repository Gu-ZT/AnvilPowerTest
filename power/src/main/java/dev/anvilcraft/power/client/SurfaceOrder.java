package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

/// 平衡空间树的叶序。仅作为加速提示，移动后重新拟合每个节点边界，不依赖点的旧位置。
final class SurfaceOrder {
    private static final int LOCAL_NEIGHBORS = 32;
    private static final int DENSE_NEIGHBORS = 96;
    private static final double MAX_DRIFT = 16;
    private final int[] order;
    private final int[] axes;
    private final double[] planes;
    private final int[][] neighbors;
    private final Vec3[] anchors;
    private final double[] radii;

    SurfaceOrder(List<PowerRange> ranges) {
        this.order = new int[ranges.size()];
        this.anchors = new Vec3[ranges.size()];
        this.radii = new double[ranges.size()];
        for (int i = 0; i < this.order.length; i++) {
            this.order[i] = i;
            PowerRange range = ranges.get(i);
            this.anchors[i] = range.center();
            if (range instanceof Sphere sphere) {
                this.radii[i] = sphere.radius();
            }
        }
        this.axes = new int[ranges.size()];
        this.planes = new double[ranges.size()];
        this.neighbors = new int[ranges.size()][];
        this.split(0, this.order.length);
        // 普通网格维持较小的候选表。局部密集行会占满它，连相邻行、行尾的反方向邻居都可能遗漏。
        // 对这样的批次扩大搜索，仍只收集有界的裁剪提示，不裁掉任何范围或遮挡查询。
        if (!this.findNeighbors(false)) {
            this.findNeighbors(true);
        }
    }

    private boolean findNeighbors(boolean dense) {
        var nearby = new int[dense ? DENSE_NEIGHBORS : LOCAL_NEIGHBORS];
        for (int i = 0; i < this.order.length; i++) {
            int local = this.order[i];
            double size = this.radii[local];
            if (size > 0) {
                double radius = dense ? size : size * 0.5;
                int count = this.collect(local, nearby, 0, 0, this.order.length, radius);
                if (!dense && count == nearby.length) {
                    return false;
                }
                if (!dense && count < 4) {
                    count = this.collect(local, nearby, 0, 0, this.order.length, size);
                }
                this.neighbors[i] = Arrays.copyOf(nearby, count);
            }
        }
        return true;
    }

    boolean matches(List<PowerRange> ranges) {
        if (this.order.length != ranges.size()) {
            return false;
        }
        for (int i = 0; i < this.order.length; i++) {
            PowerRange range = ranges.get(i);
            double radius = range instanceof Sphere sphere ? sphere.radius() : 0;
            if (radius != this.radii[i]) {
                return false;
            }
            // 两球各移动四分之一半径，就能跨过原本的半径一半搜索圈。小球不应沿用固定 16 格的阈值。
            double tolerance = MAX_DRIFT;
            if (radius > 0) {
                tolerance = Math.min(MAX_DRIFT, radius * 0.25);
            }
            if (this.anchors[i].distanceToSqr(range.center()) > tolerance * tolerance) {
                return false;
            }
        }
        return true;
    }

    int index(int leaf) {
        return this.order[leaf];
    }

    int[] neighbors(int leaf) {
        return this.neighbors[leaf];
    }

    private int collect(int local, int[] result, int count, int from, int end, double radius) {
        if (count == result.length) {
            return count;
        }
        Vec3 center = this.anchors[local];
        if (from + 1 == end) {
            int other = this.order[from];
            if (local != other && this.radii[other] > 0 && center.distanceToSqr(this.anchors[other]) <= radius * radius) {
                result[count++] = other;
            }
            return count;
        }
        int mid = (from + end) / 2;
        int axis = this.axes[mid];
        double delta = component(center, axis) - this.planes[mid];
        // 先查球心所在一侧，防止定长表被远端叶子占满。
        if (delta <= 0) {
            count = this.collect(local, result, count, from, mid, radius);
            if (delta >= -radius) {
                count = this.collect(local, result, count, mid, end, radius);
            }
        } else {
            count = this.collect(local, result, count, mid, end, radius);
            if (delta <= radius) {
                count = this.collect(local, result, count, from, mid, radius);
            }
        }
        return count;
    }

    private static double component(Vec3 p, int axis) {
        return switch (axis) {
            case 0 -> p.x;
            case 1 -> p.y;
            default -> p.z;
        };
    }

    private void split(int from, int end) {
        if (end - from < 2) {
            return;
        }
        Vec3 origin = this.anchors[this.order[from]];
        double x0 = origin.x;
        double x1 = origin.x;
        double y0 = origin.y;
        double y1 = origin.y;
        double z0 = origin.z;
        double z1 = origin.z;
        for (int i = from + 1; i < end; i++) {
            Vec3 p = this.anchors[this.order[i]];
            x0 = Math.min(x0, p.x);
            x1 = Math.max(x1, p.x);
            y0 = Math.min(y0, p.y);
            y1 = Math.max(y1, p.y);
            z0 = Math.min(z0, p.z);
            z1 = Math.max(z1, p.z);
        }
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        int mid = (from + end) / 2;
        if (dx >= dz && dx >= dy) {
            IntArrays.quickSort(this.order, from, end, (a, b) -> Double.compare(this.anchors[a].x, this.anchors[b].x));
        } else if (dz >= dy) {
            this.axes[mid] = 2;
            IntArrays.quickSort(this.order, from, end, (a, b) -> Double.compare(this.anchors[a].z, this.anchors[b].z));
        } else {
            this.axes[mid] = 1;
            IntArrays.quickSort(this.order, from, end, (a, b) -> Double.compare(this.anchors[a].y, this.anchors[b].y));
        }
        this.planes[mid] = component(this.anchors[this.order[mid]], this.axes[mid]);
        this.split(from, mid);
        this.split(mid, end);
    }
}
