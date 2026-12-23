package dev.anvilcraft.power.client;

import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

/// 平衡空间树的叶序。仅作为加速提示，移动后重新拟合每个节点边界，不依赖点的旧位置。
final class SurfaceOrder {
    private static final int MAX_NEIGHBORS = 32;
    private final int[] order;
    private final int[] axes;
    private final double[] planes;
    private final int[][] neighbors;
    private final Vec3[] anchors;

    SurfaceOrder(List<PowerRange> ranges) {
        this.order = new int[ranges.size()];
        this.anchors = new Vec3[ranges.size()];
        for (int i = 0; i < this.order.length; i++) {
            this.order[i] = i;
            this.anchors[i] = ranges.get(i).center();
        }
        this.axes = new int[ranges.size()];
        this.planes = new double[ranges.size()];
        this.neighbors = new int[ranges.size()][];
        this.split(0, this.order.length);
        var nearby = new int[MAX_NEIGHBORS];
        for (int i = 0; i < this.order.length; i++) {
            int local = this.order[i];
            if (ranges.get(local) instanceof Sphere sphere) {
                double radius = sphere.radius() * 0.5;
                int count = this.collect(local, nearby, 0, 0, this.order.length, radius);
                // 半径 3、间距 2 的中继会错过全部邻球。近邻不足时再扩到一倍半径；
                // 密集大网保留原来的小搜索圈，避免较远的球先占满定长表。
                if (count < 4) {
                    count = this.collect(local, nearby, 0, 0, this.order.length, sphere.radius());
                }
                this.neighbors[i] = Arrays.copyOf(nearby, count);
            }
        }
    }

    boolean matches(List<PowerRange> ranges) {
        if (this.order.length != ranges.size()) {
            return false;
        }
        for (int i = 0; i < this.order.length; i++) {
            if (this.anchors[i].distanceToSqr(ranges.get(i).center()) > 256
                || (this.neighbors[i] == null && ranges.get(this.order[i]) instanceof Sphere)) {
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
            if (local != other && center.distanceToSqr(this.anchors[other]) <= radius * radius) {
                result[count++] = other;
            }
            return count;
        }
        int mid = (from + end) / 2;
        int axis = this.axes[mid];
        double delta = component(center, axis) - this.planes[mid];
        if (delta <= radius) {
            count = this.collect(local, result, count, from, mid, radius);
        }
        if (delta >= -radius) {
            count = this.collect(local, result, count, mid, end, radius);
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
