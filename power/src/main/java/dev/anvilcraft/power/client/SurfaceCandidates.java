package dev.anvilcraft.power.client;

import java.nio.ByteBuffer;

/// 提交线程独占的叶节点候选表。只缓存相对地址，不保留帧、世界、相机或 GPU 缓冲引用。
/// 叶顺序仅由树的大小决定；即使成员换序，只要所有新代理仍被各自旧的扩张盒包含，就不会漏项。
final class SurfaceCandidates {
    private static final float GUARD = 1;
    private static final int MAX_CANDIDATES = 80;
    private final float[] envelopes;
    private final int[] offsets;
    private final int[] lengths;
    private final int[] leaves;
    private int size;
    private boolean ready;

    SurfaceCandidates(int capacity) {
        this.envelopes = new float[capacity * 6];
        this.offsets = new int[capacity];
        this.lengths = new int[capacity];
        this.leaves = new int[capacity * SurfaceWriter.LOCAL_BUDGET];
    }

    int capacity() {
        return this.offsets.length;
    }

    int length(int leaf) {
        return this.lengths[leaf];
    }

    int offset(int leaf) {
        return this.offsets[leaf];
    }

    int node(int index) {
        return this.leaves[index];
    }

    // 直接检查本帧写入的相机相对 float，不能从中心位移推断裁剪盒的变化，也不能忽略相机移动。
    private boolean contains(ByteBuffer buffer, int first, int count) {
        if (this.size != count) {
            return false;
        }
        int pos = (first + 5) * 16;
        for (int i = 0; i < count * 6; i += 6) {
            if (!(buffer.getFloat(pos) >= this.envelopes[i] && buffer.getFloat(pos + 4) >= this.envelopes[i + 1]
                && buffer.getFloat(pos + 8) >= this.envelopes[i + 2] && buffer.getFloat(pos + 16) <= this.envelopes[i + 3]
                && buffer.getFloat(pos + 20) <= this.envelopes[i + 4] && buffer.getFloat(pos + 24) <= this.envelopes[i + 5])) {
                return false;
            }
            pos += SurfaceWriter.STRIDE * 16;
        }
        return true;
    }

    // 先观察一帧。传送、切网或镜头快速移动时持续走原路径，不在每帧先重建候选表再做一次筛选。
    boolean prepare(ByteBuffer buffer, int first, int count, int root, int limit) {
        boolean stable = this.contains(buffer, first, count);
        if (stable && this.ready) {
            return true;
        }
        this.ready = false;
        this.size = count;
        int next = 0;
        for (int i = 0; i < count; i++) {
            int body = first + SurfaceWriter.STRIDE * i;
            int pos = (body + 5) * 16;
            for (int axis = 0; axis < 3; axis++) {
                this.envelopes[6 * i + axis] = buffer.getFloat(pos + axis * 4) - GUARD;
                this.envelopes[6 * i + axis + 3] = buffer.getFloat(pos + 16 + axis * 4) + GUARD;
            }
            if (!stable) {
                continue;
            }
            this.offsets[i] = next;
            int length = this.collect(buffer, body, i * 6, root, limit, next);
            this.lengths[i] = length;
            if (length >= 0) {
                next += length;
            }
        }
        this.ready = stable;
        return stable;
    }

    // 查询盒和被查节点都要扩张。沿当前树顺序收集，保留重合球的先后关系；预算不足时仍从根遍历。
    private int collect(ByteBuffer buffer, int body, int index, int root, int limit, int start) {
        float x = this.envelopes[index] - SurfaceWriter.MARGIN;
        float y = this.envelopes[index + 1] - SurfaceWriter.MARGIN;
        float z = this.envelopes[index + 2] - SurfaceWriter.MARGIN;
        float u = this.envelopes[index + 3] + SurfaceWriter.MARGIN;
        float v = this.envelopes[index + 4] + SurfaceWriter.MARGIN;
        float w = this.envelopes[index + 5] + SurfaceWriter.MARGIN;
        int end = Math.min(start + MAX_CANDIDATES, this.size * SurfaceWriter.LOCAL_BUDGET);
        int next = start;
        int node = root;
        while (node < limit) {
            int pos = node * 16;
            int tag = (int) buffer.getFloat(pos + 12);
            if (buffer.getFloat(pos) - GUARD > u || buffer.getFloat(pos + 4) - GUARD > v || buffer.getFloat(pos + 8) - GUARD > w
                || buffer.getFloat(pos + 16) + GUARD < x || buffer.getFloat(pos + 20) + GUARD < y
                || buffer.getFloat(pos + 24) + GUARD < z) {
                node = tag > 0 ? tag : node + 2;
                continue;
            }
            if (tag < 0 && -tag != body) {
                if (next == end) {
                    return -1;
                }
                this.leaves[next++] = node - root;
            }
            node += 2;
        }
        return next - start;
    }
}
