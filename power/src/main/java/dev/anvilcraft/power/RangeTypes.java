package dev.anvilcraft.power;

import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/// 只计数当前网络空间中的扩展类型。在修改端口或索引前验证最终共存的配对，不能等移动到相交时才失败。
final class RangeTypes {
    private Map<Class<?>, Integer> counts = new HashMap<>();

    private static boolean builtin(@Nullable PowerRange range) {
        return range == null || range instanceof Sphere || range instanceof OrientedBox;
    }

    private static boolean builtin(@Nullable PowerRanges ranges) {
        return ranges == null || (builtin(ranges.body()) && builtin(ranges.transmission()) && builtin(ranges.supply()));
    }

    void replace(@Nullable PowerRanges before, @Nullable PowerRanges after) {
        if (builtin(before) && builtin(after)) {
            return;
        }
        var next = new HashMap<>(this.counts);
        change(next, before, after);
        this.commit(next);
    }

    void apply(PowerBatch batch) {
        Map<Class<?>, Integer> next = null;
        for (var entry : batch.changes.entrySet()) {
            PowerPort port = entry.getKey();
            PendingPort pending = entry.getValue();
            PowerRanges before = port.grid() == PowerGrid.DETACHED ? null : port.ranges();
            PowerRanges after = pending.closing ? null : pending.ranges;
            if (before == after || (builtin(before) && builtin(after))) {
                continue;
            }
            if (next == null) {
                next = new HashMap<>(this.counts);
            }
            change(next, before, after);
        }
        if (next != null) {
            this.commit(next);
        }
    }

    private static void change(Map<Class<?>, Integer> next, @Nullable PowerRanges before, @Nullable PowerRanges after) {
        if (before != null) {
            count(next, before.body(), -1);
            count(next, before.transmission(), -1);
            count(next, before.supply(), -1);
        }
        if (after != null) {
            count(next, after.body(), 1);
            count(next, after.transmission(), 1);
            count(next, after.supply(), 1);
        }
    }

    private static void count(Map<Class<?>, Integer> next, @Nullable PowerRange range, int change) {
        if (range != null && !builtin(range)) {
            next.merge(range.getClass(), change, (a, b) -> a + b == 0 ? null : a + b);
        }
    }

    private void commit(Map<Class<?>, Integer> next) {
        for (Class<?> added : next.keySet()) {
            if (!this.counts.containsKey(added)) {
                RangeIntersections.require(added, Sphere.class);
                RangeIntersections.require(added, OrientedBox.class);
                for (Class<?> other : next.keySet()) {
                    RangeIntersections.require(added, other);
                }
            }
        }
        this.counts = next;
    }
}
