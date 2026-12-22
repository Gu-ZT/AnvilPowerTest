package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/// 每网至多一份待完成的剖分，期间的移动由下一次提交合并；共用有界工作队列，不在渲染线程等待。
final class RelayLinks {
    private static final int SYNCHRONOUS_LIMIT = 96;
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8), Thread.ofPlatform().daemon().name("Power triangulation").factory());
    private final Executor executor;
    private @Nullable FutureTask<LinkTopology> pending;
    private @Nullable LinkTopology topology;
    private long requested = Long.MIN_VALUE;
    private long completed = Long.MIN_VALUE;
    private List<RelayPoint> submitted = List.of();
    private List<RelayPoint> previous = List.of();
    private List<LineSegment> projected = List.of();

    RelayLinks() {
        this(WORKER);
    }

    RelayLinks(Executor executor) {
        this.executor = executor;
    }

    void prepare(List<RelayPoint> points, long tick) {
        if (!this.matches(points)) {
            this.reset();
        }
        this.collect();
        boolean small = points.size() <= SYNCHRONOUS_LIMIT;
        if (this.pending == null && (small || tick != this.requested) && !points.equals(this.submitted)) {
            final var snapshot = List.copyOf(points);
            if (small) {
                this.topology = new LinkTopology(snapshot);
                this.completed = tick;
            } else {
                var task = new FutureTask<>(() -> new LinkTopology(snapshot));
                try {
                    this.executor.execute(task);
                    this.pending = task;
                } catch (RejectedExecutionException busy) {
                    // 其余网络已经占满队列，下帧仍只尝试最新快照，不阻塞或在这里同步回退。
                    return;
                }
            }
            this.submitted = snapshot;
            this.requested = tick;
        }
    }

    private void collect() {
        if (this.pending != null && this.pending.isDone()) {
            this.topology = this.pending.resultNow();
            this.pending = null;
            this.completed = this.requested;
            this.previous = List.of();
        }
    }

    List<LineSegment> project(List<RelayPoint> points) {
        // 外壳的空间树建立期间可能已有结果，仍只收取已完成的任务，不等下一帧也不阻塞。
        this.collect();
        if (this.topology == null) {
            return List.of();
        }
        if (!points.equals(this.previous)) {
            this.projected = this.topology.project(points);
            this.previous = List.copyOf(points);
        }
        return this.projected;
    }

    private boolean matches(List<RelayPoint> points) {
        if (points.size() != this.submitted.size()) {
            return false;
        }
        for (int i = 0; i < points.size(); i++) {
            if (points.get(i).id() != this.submitted.get(i).id()) {
                return false;
            }
        }
        return true;
    }

    long age(long tick) {
        if (this.completed == Long.MIN_VALUE || (this.pending == null && this.submitted.equals(this.previous))) {
            return 0;
        }
        return Math.max(0, tick - this.completed);
    }

    void reset() {
        if (this.pending != null) {
            this.pending.cancel(false);
            WORKER.remove(this.pending);
        }
        this.pending = null;
        this.topology = null;
        this.submitted = List.of();
        this.previous = List.of();
        this.projected = List.of();
        this.requested = Long.MIN_VALUE;
        this.completed = Long.MIN_VALUE;
    }
}
