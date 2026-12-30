package dev.anvilcraft.power.client;

import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;

/// 以 RGBA32F 编排：四个头部向量，每体七个原点相对向量，每个深度优先树节点两个原点相对向量。
/// 叶节点以负数编码体下标，内部节点记录不命中时的下一个节点，片元着色器无需栈。
final class SurfaceWriter {
    static final int STRIDE = 7;
    static final int LOCAL_BUDGET = 32;
    private static final int MAX_LOCAL = 64;
    static final float MARGIN = 1.5f;
    private final int[] indirect = new int[MAX_LOCAL];
    private int local;
    private final ByteBuffer buffer;
    private final Vec3 origin;
    private int body;
    private int cursor;
    private int limit;
    private int root;

    SurfaceWriter(ByteBuffer buffer, Vec3 origin, int count) {
        this.buffer = buffer;
        this.origin = origin;
        this.cursor = 4 + STRIDE * count;
        this.local = this.cursor + 4 * count;
    }

    static int bytes(int count) {
        return (4 + (STRIDE + 4 + LOCAL_BUDGET) * count) * 16;
    }

    void write(SurfaceBatch batch) {
        this.write(batch, null);
    }

    void write(SurfaceBatch batch, @Nullable SurfaceCandidates candidates) {
        this.root = this.cursor;
        this.limit = this.root + 4 * batch.ranges().size() - 2;
        int first = this.body;
        this.node(batch, 0, batch.ranges().size());
        // 同网供电树紧邻传电树之前。根节点的高界第四分量保存其起点，零表示没有供电外壳。
        if (batch.transmission() && batch.supplyCount() > 0) {
            this.put(this.root + 1, 3, this.root - (4 * batch.supplyCount() - 2));
        }
        if (candidates != null && !candidates.prepare(this.buffer, 4 + STRIDE * first, this.body - first, this.root, this.limit)) {
            candidates = null;
        }
        for (int i = first; i < this.body; i++) {
            int start = 4 + STRIDE * i;
            int leaf = i - first;
            if (candidates != null && candidates.length(leaf) >= 0) {
                int from = candidates.offset(leaf);
                this.gather(start, candidates, from, from + candidates.length(leaf));
            } else {
                this.gather(start, null, this.root, this.limit);
            }
        }
    }

    // 每体三个轴向量的 w 分别记录局部表的起点、球与间接项的分界、终点。零起点使用完整树。
    // 共享全帧预算，允许边缘处比内层多用一些槽。表不完整时不提交任何部分结果。
    private void gather(int start, @Nullable SurfaceCandidates candidates, int position, int stop) {
        this.put(start + 2, 3, 0);
        if (this.get(start + 5, 0) > this.get(start + 6, 0)) {
            return;
        }
        boolean sphere = this.get(start, 3) > 0;
        int end = Math.min(this.local + MAX_LOCAL, this.buffer.limit() / 16);
        int count = 0;
        final float x = this.get(start + 5, 0) - MARGIN;
        final float y = this.get(start + 5, 1) - MARGIN;
        final float z = this.get(start + 5, 2) - MARGIN;
        final float u = this.get(start + 6, 0) + MARGIN;
        final float v = this.get(start + 6, 1) + MARGIN;
        final float w = this.get(start + 6, 2) + MARGIN;
        int next = this.local;
        while (position < stop) {
            int node;
            if (candidates == null) {
                node = position;
                position += 2;
            } else {
                node = this.root + candidates.node(position++);
            }
            int tag = (int) this.get(node, 3);
            if (this.get(node, 0) > u || this.get(node, 1) > v || this.get(node, 2) > w
                || this.get(node + 1, 0) < x || this.get(node + 1, 1) < y || this.get(node + 1, 2) < z) {
                if (tag > 0) {
                    position = tag;
                }
                continue;
            }
            if (tag >= 0 || -tag == start) {
                continue;
            }
            if (next + count >= end) {
                return;
            }
            int other = -tag;
            if (sphere && this.get(other, 3) > 0 && !this.sameCenter(start, other)) {
                // 逐个复制 RGBA32F 向量，不为每个邻球启动一次缓冲区批量复制。
                int address = other * 16;
                this.buffer.putLong(next * 16, this.buffer.getLong(address));
                this.buffer.putLong(next * 16 + 8, this.buffer.getLong(address + 8));
                next++;
            } else {
                // 盒子、重合球需要完整的基轴或稳定的顺序，保留原叶节点地址。
                this.indirect[count++] = node;
            }
        }
        this.put(start + 2, 3, this.local);
        this.put(start + 3, 3, next);
        for (int i = 0; i < count; i++) {
            this.put(next++, 0, this.indirect[i]);
        }
        this.put(start + 4, 3, next);
        this.local = next;
    }

    private boolean sameCenter(int a, int b) {
        return this.get(a, 0) == this.get(b, 0) && this.get(a, 1) == this.get(b, 1) && this.get(a, 2) == this.get(b, 2);
    }

    int writtenBytes() {
        return this.local * 16;
    }

    private void node(SurfaceBatch batch, int from, int end) {
        int node = this.cursor;
        this.cursor += 2;
        if (end == from + 1) {
            this.leaf(batch, from, node);
            return;
        }
        int middle = (from + end) / 2;
        int left = this.cursor;
        this.node(batch, from, middle);
        int right = this.cursor;
        this.node(batch, middle, end);
        for (int i = 0; i < 3; i++) {
            this.put(node, i, Math.min(this.get(left, i), this.get(right, i)));
            this.put(node + 1, i, Math.max(this.get(left + 1, i), this.get(right + 1, i)));
        }
        this.put(node, 3, this.cursor);
        this.put(node + 1, 3, 0);
    }

    private void leaf(SurfaceBatch batch, int index, int node) {
        int local = batch.order().index(index);
        PowerRange range = batch.ranges().get(local);
        int start = 4 + STRIDE * this.body++;
        Vec3 p = range.center();
        if (range instanceof Sphere sphere) {
            double r = sphere.radius();
            this.vector(start, p, r);
            this.row(start + 1, 0, 0, 0, 0);
            this.tighten(batch, index, start, p, r);
            // 任意被覆盖点至少属于一个幂距离最小的球的根平面交集，故遮挡查询也可用收紧后的边界。
            for (int i = 0; i < 3; i++) {
                this.put(node, i, this.get(start + 5, i));
                this.put(node + 1, i, this.get(start + 6, i));
            }
        } else if (range instanceof OrientedBox box) {
            this.vector(start, p, -1);
            Vec3 size = box.halfSize();
            this.row(start + 1, size.x, size.y, size.z, 0);
            var rotation = box.rotation();
            for (int i = 0; i < 3; i++) {
                var axis = new Vector3d();
                axis.setComponent(i, 1);
                rotation.transform(axis);
                this.row(start + 2 + i, axis.x, axis.y, axis.z, 0);
            }
            var b = box.bounds();
            if (insideSphere(batch, index, box)) {
                // 严格内含的盒子既不会改变外壳，也不可能是交线。空包围盒仍保留稳定的节点地址。
                this.empty(node);
                this.empty(start + 5);
            } else {
                this.bounds(node, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
                this.bounds(start + 5, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
            }
        } else {
            throw new IllegalStateException("解析管线不支持此范围: " + range.getClass().getName());
        }
        int color = batch.rgb() + 1;
        this.put(start + 1, 3, batch.deficit() ? -color : color);
        this.put(start + 5, 3, batch.transmission() ? -this.root : this.root);
        this.put(start + 6, 3, this.limit);
        this.put(node, 3, -start);
        this.put(node + 1, 3, 0);
    }

    // 若球面上一点未被另一球覆盖，必有 2 * dot(q - p, x - p) <= |q - p|² + r² - s²。
    // 用附近少数球的根平面收紧光栅化外包盒。漏选只会增大代理，最终可见性仍由整棵树决定。
    private void tighten(SurfaceBatch batch, int index, int start, Vec3 p, double r) {
        double x0 = -r;
        double y0 = -r;
        double z0 = -r;
        double x1 = r;
        double y1 = r;
        double z1 = r;
        int[] neighbors = batch.order().neighbors(index);
        for (int pass = 0; pass < 2; pass++) {
            for (int i : neighbors) {
                if (!(batch.ranges().get(i) instanceof Sphere sphere)) {
                    continue;
                }
                double x = sphere.center().x - p.x;
                double y = sphere.center().y - p.y;
                double z = sphere.center().z - p.z;
                double d = (x * x + y * y + z * z + r * r - sphere.radius() * sphere.radius()) * 0.5;
                double a = x * (x < 0 ? x1 : x0);
                double b = y * (y < 0 ? y1 : y0);
                double c = z * (z < 0 ? z1 : z0);
                if (x > 0) {
                    x1 = Math.min(x1, (d - b - c) / x);
                } else if (x < 0) {
                    x0 = Math.max(x0, (d - b - c) / x);
                }
                if (y > 0) {
                    y1 = Math.min(y1, (d - a - c) / y);
                } else if (y < 0) {
                    y0 = Math.max(y0, (d - a - c) / y);
                }
                if (z > 0) {
                    z1 = Math.min(z1, (d - a - b) / z);
                } else if (z < 0) {
                    z0 = Math.max(z0, (d - a - b) / z);
                }
            }
        }
        this.bounds(start + 5, p.x + x0, p.y + y0, p.z + z0, p.x + x1, p.y + y1, p.z + z1);
    }

    private static boolean insideSphere(SurfaceBatch batch, int leaf, OrientedBox box) {
        double outer = box.halfSize().length();
        int end = Math.min(leaf + 17, batch.ranges().size());
        for (int i = Math.max(0, leaf - 16); i < end; i++) {
            if (batch.ranges().get(batch.order().index(i)) instanceof Sphere sphere) {
                double inner = sphere.radius() - outer;
                if (inner > 0 && sphere.center().distanceToSqr(box.center()) < inner * inner) {
                    return true;
                }
            }
        }
        return false;
    }

    private void empty(int start) {
        this.row(start, Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, 0);
        this.row(start + 1, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, 0);
    }

    private void bounds(int index, double x, double y, double z, double u, double v, double w) {
        this.row(index, x - this.origin.x, y - this.origin.y, z - this.origin.z, 0);
        this.row(index + 1, u - this.origin.x, v - this.origin.y, w - this.origin.z, 0);
    }

    private void vector(int index, Vec3 p, double w) {
        this.row(index, p.x - this.origin.x, p.y - this.origin.y, p.z - this.origin.z, w);
    }

    private void row(int index, double x, double y, double z, double w) {
        int offset = index * 16;
        this.buffer.putFloat(offset, (float) x).putFloat(offset + 4, (float) y)
            .putFloat(offset + 8, (float) z).putFloat(offset + 12, (float) w);
    }

    private float get(int index, int component) {
        return this.buffer.getFloat(index * 16 + component * 4);
    }

    private void put(int index, int component, float value) {
        this.buffer.putFloat(index * 16 + component * 4, value);
    }
}
