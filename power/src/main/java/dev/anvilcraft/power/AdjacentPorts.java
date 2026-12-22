package dev.anvilcraft.power;

import java.util.AbstractList;
import java.util.Arrays;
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

    // 只有整分量的所有端口都已退出索引时才可以单边清空。
    void forgetAll() {
        Arrays.fill(this.entries, 0, this.count, null);
        this.count = 0;
    }
}
