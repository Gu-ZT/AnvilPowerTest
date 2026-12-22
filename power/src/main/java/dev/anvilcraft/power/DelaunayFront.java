package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.HashCommon;

/// 一次插入新建的侧面都含同一个顶点，故只需用剩余两点配对。按插入序号区分代次，
/// 已配对的槽留在原探测链上，不做逐项移位、整表清零或跨帧缓存。
final class DelaunayFront {
    private long[] keys = new long[0];
    private int[] generation = new int[0];
    private DelaunayTetrahedron[] open = new DelaunayTetrahedron[0];

    void reserve(int removed) {
        // 每个被移除的四面体至多贡献四个外面，每个外面至多产生三个待配对侧面。
        int capacity = HashCommon.arraySize(Math.multiplyExact(12, removed), 0.75f);
        if (capacity > this.open.length) {
            this.keys = new long[capacity];
            this.generation = new int[capacity];
            this.open = new DelaunayTetrahedron[capacity];
        }
    }

    void pair(DelaunayTetrahedron cell, int slot, int first, int second) {
        long key = (long) first << 32 | second;
        int mask = this.open.length - 1;
        int i = (int) HashCommon.mix(key) & mask;
        while (this.generation[i] == cell.d && this.keys[i] != key) {
            i = (i + 1) & mask;
        }
        if (this.generation[i] != cell.d || this.open[i] == null) {
            this.generation[i] = cell.d;
            this.keys[i] = key;
            this.open[i] = cell;
            return;
        }
        var other = this.open[i];
        this.open[i] = null;
        cell.adjacent[slot] = other;
        other.adjacent[other.face(first, second, cell.d)] = cell;
    }
}
