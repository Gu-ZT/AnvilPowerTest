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

    void replace(@Nullable PowerRange before, @Nullable PowerRange after) {
        if (builtin(before) && builtin(after)) {
            return;
        }
        if (after == null || builtin(after) || this.counts.containsKey(after.getClass())) {
            change(this.counts, before, after);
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
            PowerRange before = port.grid() == PowerGrid.DETACHED ? null : port.range();
            PowerRange after = pending.closing ? null : pending.range;
            if (before != null && after != null && before.getClass() == after.getClass()) {
                continue;
            }
            if (builtin(before) && builtin(after)) {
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

    private static void change(Map<Class<?>, Integer> next, @Nullable PowerRange before, @Nullable PowerRange after) {
        if (before != null && !builtin(before)) {
            next.compute(before.getClass(), (type, count) -> count == 1 ? null : count - 1);
        }
        if (after != null && !builtin(after)) {
            next.merge(after.getClass(), 1, Integer::sum);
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
