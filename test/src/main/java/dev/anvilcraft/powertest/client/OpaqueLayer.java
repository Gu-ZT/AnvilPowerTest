package dev.anvilcraft.powertest.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.function.Predicate;

/// 只利用相机附近的一层完整不透明方块，逐帧重建空洞前缀和。单个采样点不构成遮挡证明。
final class OpaqueLayer {
    private static final int REACH = 12;
    private static final int RADIUS = 14;
    private static final int SIZE = RADIUS * 2 + 1;
    private static final int STRIDE = SIZE + 1;
    private static final double GUARD = 0.01;
    private final int[] holes = new int[STRIDE * STRIDE];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private Direction.Axis axis = Direction.Axis.Y;
    private int sign;
    private double cameraDepth;
    private double cameraU;
    private double cameraV;
    private double distance;
    private int originU;
    private int originV;

    boolean ready() {
        return this.distance > 0;
    }

    void reset() {
        this.distance = 0;
    }

    // 沿视线主轴尝试最多 11 层，每层先探测中心和四个偏移点。未命中只会少剔除。
    void prepare(Vec3 camera, Vector3fc forward, Predicate<BlockPos> opaque) {
        this.reset();
        this.axis = Direction.getApproximateNearest(forward.x(), forward.y(), forward.z()).getAxis();
        double depth = this.axis.choose(forward.x(), forward.y(), forward.z());
        if (Math.abs(depth) < 0.5) {
            return;
        }
        this.sign = depth > 0 ? 1 : -1;
        this.cameraDepth = this.axis.choose(camera.x, camera.y, camera.z);
        this.cameraU = this.axis.choose(camera.y, camera.z, camera.x);
        this.cameraV = this.axis.choose(camera.z, camera.x, camera.y);
        double du = this.axis.choose(forward.y(), forward.z(), forward.x()) / Math.abs(depth);
        double dv = this.axis.choose(forward.z(), forward.x(), forward.y()) / Math.abs(depth);
        for (int step = 2; step <= REACH; step++) {
            int layer = (int) Math.floor(this.cameraDepth) + this.sign * step;
            int face = layer;
            if (this.sign < 0) {
                face++;
            }
            double d = Math.abs(face - this.cameraDepth);
            int u = (int) Math.floor(this.cameraU + d * du);
            int v = (int) Math.floor(this.cameraV + d * dv);
            if (opaque.test(this.at(layer, u, v)) || opaque.test(this.at(layer, u - 3, v)) || opaque.test(this.at(layer, u + 3, v))
                || opaque.test(this.at(layer, u, v - 3)) || opaque.test(this.at(layer, u, v + 3))) {
                this.distance = d;
                this.originU = u - RADIUS;
                this.originV = v - RADIUS;
                this.scan(layer, opaque);
                return;
            }
        }
    }

    private BlockPos at(int layer, int u, int v) {
        return switch (this.axis) {
            case X -> this.pos.set(layer, u, v);
            case Y -> this.pos.set(v, layer, u);
            case Z -> this.pos.set(u, v, layer);
        };
    }

    private void scan(int layer, Predicate<BlockPos> opaque) {
        for (int v = 0; v < SIZE; v++) {
            int row = 0;
            for (int u = 0; u < SIZE; u++) {
                if (!opaque.test(this.at(layer, u + this.originU, v + this.originV))) {
                    row++;
                }
                int i = (v + 1) * STRIDE + u + 1;
                this.holes[i] = this.holes[i - STRIDE] + row;
            }
        }
    }

    // 透视投影的分母严格为正，两个横轴的极值都在 AABB 角点上。整个矩形必须在表内且没有空洞。
    boolean hides(AABB bounds) {
        if (!this.ready()) {
            return false;
        }
        double a = this.sign * (this.axis.choose(bounds.minX, bounds.minY, bounds.minZ) - this.cameraDepth);
        double b = this.sign * (this.axis.choose(bounds.maxX, bounds.maxY, bounds.maxZ) - this.cameraDepth);
        double near = Math.min(a, b);
        if (near <= this.distance + 1 + GUARD) {
            return false;
        }
        double low = this.distance / Math.max(a, b);
        double high = this.distance / near;
        double left = this.axis.choose(bounds.minY, bounds.minZ, bounds.minX) - this.cameraU;
        double right = this.axis.choose(bounds.maxY, bounds.maxZ, bounds.maxX) - this.cameraU;
        double top = this.axis.choose(bounds.minZ, bounds.minX, bounds.minY) - this.cameraV;
        double bottom = this.axis.choose(bounds.maxZ, bounds.maxX, bounds.maxY) - this.cameraV;
        int u0 = (int) Math.floor(this.cameraU + Math.min(left * low, left * high) - GUARD) - this.originU;
        int u1 = (int) Math.floor(this.cameraU + Math.max(right * low, right * high) + GUARD) - this.originU + 1;
        int v0 = (int) Math.floor(this.cameraV + Math.min(top * low, top * high) - GUARD) - this.originV;
        int v1 = (int) Math.floor(this.cameraV + Math.max(bottom * low, bottom * high) + GUARD) - this.originV + 1;
        if (u0 < 0 || u1 > SIZE || u1 <= u0 || v0 < 0 || v1 > SIZE || v1 <= v0) {
            return false;
        }
        return this.holes[v1 * STRIDE + u1] - this.holes[v1 * STRIDE + u0]
            == this.holes[v0 * STRIDE + u1] - this.holes[v0 * STRIDE + u0];
    }
}
