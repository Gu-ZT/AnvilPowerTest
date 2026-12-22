package dev.anvilcraft.power;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;

/// 稠密双向邻接表。每条边记下反向槽位，删除时用最后一条边填空并修正其反向槽位。
final class AdjacentPorts extends AbstractList<PowerPort> implements RandomAccess {
    private static final PowerPort[] EMPTY = new PowerPort[0];
    private static final int[] NO_SLOTS = new int[0];
    private PowerPort[] entries = EMPTY;
    private int[] reverse = NO_SLOTS;
    private int count;

    /// 读取指定槽位的邻居，不保证跨写入的迭代顺序。
    ///
    /// @param index 邻接表下标
    /// @return 对面的端口
    @Override
    public PowerPort get(int index) {
        return this.entries[Objects.checkIndex(index, this.count)];
    }

    /// 获取端口当前的度。
    ///
    /// @return 相交邻居数
    @Override
    public int size() {
        return this.count;
    }

    // 空图重建分为两遍。第一遍只保存先前端口，累计各端点的最终度，不需要扩容。
    void stage(List<PowerPort> earlier) {
        this.entries = earlier.toArray(EMPTY);
        this.count = this.entries.length;
        for (PowerPort other : this.entries) {
            other.neighbors.count++;
        }
    }

    // 必须与第一遍同序。前驱数组已经定长，其尾部为后继反向边留有确切数量的空槽。
    void complete(PowerPort owner) {
        int earlier = this.entries.length;
        if (this.count > earlier) {
            this.entries = Arrays.copyOf(this.entries, this.count);
        }
        this.reverse = new int[this.count];
        this.count = earlier;
        for (int i = 0; i < earlier; i++) {
            AdjacentPorts other = this.entries[i].neighbors;
            this.reverse[i] = other.count;
            other.entries[other.count] = owner;
            other.reverse[other.count++] = i;
        }
    }

    static void link(PowerPort a, PowerPort b) {
        int slot = a.neighbors.count;
        a.neighbors.append(b, b.neighbors.count);
        b.neighbors.append(a, slot);
    }

    void reserve(int capacity) {
        if (capacity > this.entries.length) {
            int next = Math.max(capacity, Math.max(4, this.count + this.count / 2));
            this.entries = Arrays.copyOf(this.entries, next);
            this.reverse = Arrays.copyOf(this.reverse, next);
        }
    }

    private void append(PowerPort other, int index) {
        this.reserve(this.count + 1);
        this.entries[this.count] = other;
        this.reverse[this.count++] = index;
    }

    void cut(int index) {
        this.entries[index].neighbors.erase(this.reverse[index]);
        this.erase(index);
    }

    private void erase(int index) {
        int last = --this.count;
        if (last != index) {
            PowerPort moved = this.entries[last];
            int opposite = this.reverse[last];
            this.entries[index] = moved;
            this.reverse[index] = opposite;
            moved.neighbors.reverse[opposite] = index;
        }
        this.entries[last] = null;
    }

    // 本端口即将被丢弃。只修正幸存端口的反向槽位，两个同时退出的端口无需再互相填洞。
    void discard() {
        for (int i = 0; i < this.count; i++) {
            PowerPort other = this.entries[i];
            if (!other.reindex) {
                other.neighbors.erase(this.reverse[i]);
            }
        }
        this.forgetAll();
    }

    // 只有反向槽位已处理或整个分量同时退出时才可以单边清空。
    void forgetAll() {
        Arrays.fill(this.entries, 0, this.count, null);
        this.count = 0;
    }
}
