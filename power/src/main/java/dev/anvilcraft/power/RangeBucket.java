package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/// 每端口仅占一个槽。相邻存放球心与半径，密集网格的未命中检测无需逐个解引用端口和范围。
final class RangeBucket {
    private static final int STRIDE = 4;
    private PowerPort[] ports = new PowerPort[4];
    private double[] spheres = new double[STRIDE * this.ports.length];
    private int size;

    void add(PowerPort port) {
        if (this.size == this.ports.length) {
            int capacity = this.size * 2;
            this.ports = Arrays.copyOf(this.ports, capacity);
            this.spheres = Arrays.copyOf(this.spheres, STRIDE * capacity);
        }
        port.bucketSlot = this.size;
        this.ports[this.size++] = port;
        this.update(port);
    }

    void update(PowerPort port) {
        int offset = port.bucketSlot * STRIDE;
        if (port.range() instanceof Sphere sphere) {
            Vec3 center = sphere.center();
            this.spheres[offset] = center.x;
            this.spheres[offset + 1] = center.y;
            this.spheres[offset + 2] = center.z;
            this.spheres[offset + 3] = sphere.radius();
        } else {
            // 球半径严格大于零。盒子始终走精确形状相交检测。
            this.spheres[offset + 3] = 0;
        }
    }

    boolean remove(PowerPort port) {
        int index = port.bucketSlot;
        int last = --this.size;
        if (index != last) {
            PowerPort moved = this.ports[last];
            moved.bucketSlot = index;
            this.ports[index] = moved;
            System.arraycopy(this.spheres, last * STRIDE, this.spheres, index * STRIDE, STRIDE);
        }
        this.ports[last] = null;
        port.bucketSlot = -1;
        return this.size == 0;
    }

    void collect(@Nullable PowerPort source, @Nullable Sphere previous, List<PowerPort> result) {
        if (source != null && source.range() instanceof Sphere sphere) {
            if (previous == null) {
                this.collectSphere(source, sphere, result);
            } else if (result.size() <= RangeIndex.MAX_CHANGES) {
                this.collectChanges(source, previous, sphere, result);
            }
            return;
        }
        for (int i = 0; i < this.size; i++) {
            PowerPort other = this.ports[i];
            if (source == null || (other != source && source.range().intersects(other.range()))) {
                result.add(other);
            }
        }
    }

    // 同步移动时只有 source 改变了范围。保留严格相交结果发生变化的端点，不写入仍然相交的邻居。
    private void collectChanges(PowerPort source, Sphere previous, Sphere current, List<PowerPort> result) {
        double[] data = this.spheres;
        for (int i = 0; i < this.size; i++) {
            int offset = i * STRIDE;
            double radius = data[offset + 3];
            boolean changed;
            if (radius > 0) {
                double x = data[offset];
                double y = data[offset + 1];
                double z = data[offset + 2];
                changed = previous.overlaps(x, y, z, radius) != current.overlaps(x, y, z, radius);
            } else {
                PowerRange other = this.ports[i].range();
                changed = previous.intersects(other) != current.intersects(other);
            }
            if (changed && this.ports[i] != source) {
                result.add(this.ports[i]);
                if (result.size() > RangeIndex.MAX_CHANGES) {
                    return;
                }
            }
        }
    }

    private void collectSphere(PowerPort source, Sphere sphere, List<PowerPort> result) {
        double[] data = this.spheres;
        for (int i = 0; i < this.size; i++) {
            int offset = i * STRIDE;
            double radius = data[offset + 3];
            if (radius > 0) {
                if (sphere.overlaps(data[offset], data[offset + 1], data[offset + 2], radius) && this.ports[i] != source) {
                    result.add(this.ports[i]);
                }
            } else if (sphere.intersects(this.ports[i].range())) {
                result.add(this.ports[i]);
            }
        }
    }
}
