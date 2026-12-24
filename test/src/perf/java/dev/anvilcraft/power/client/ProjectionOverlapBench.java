package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;

import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/// 在真实缓冲区重拟合期间尝试并行投影。当帧结果未完成就同步回退，不等待后台线程，不复用旧帧。
public final class ProjectionOverlapBench {
    private static final int SIZE = 2048;
    private static final int FRAMES = 500;
    private static final Vec3 CAMERA = new Vec3(0.5, 273.62, 0.5);
    private final SurfaceCandidates candidates = new SurfaceCandidates(SIZE);
    private final ByteBuffer data = ByteBuffer.allocateDirect(SurfaceWriter.bytes(SIZE)).order(ByteOrder.nativeOrder());
    private final long[] times = new long[FRAMES];
    private final boolean parallel;
    private FutureTask<List<LineSegment>> pending;
    private int hits;
    private int busy;
    private int edges;
    private int bytes;

    private ProjectionOverlapBench(boolean parallel) {
        this.parallel = parallel;
    }

    /// 回放相同运动序列，比较顺序执行与单份并行任务的耗时，并核对每帧所有端点及外壳上传字节。
    ///
    /// @param out 输出单层、双层数据的 CSV 流
    public static void run(PrintWriter out) {
        out.println("layers,mode,frames,edges,ready,late,busy,mean_ms,p50_ms,p95_ms,p99_ms,max_ms");
        try (var pool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1),
            Thread.ofPlatform().daemon().name("Power projection probe").factory())) {
            pool.prestartCoreThread();
            measure(out, pool, 1);
            measure(out, pool, 2);
        }
    }

    private static void measure(PrintWriter out, ThreadPoolExecutor pool, int layers) {
        int width = 64 / layers;
        var points = new ArrayList<RelayPoint>(SIZE);
        var ranges = new ArrayList<PowerRange>(SIZE);
        for (int i = 0; i < SIZE; i++) {
            Vec3 center = new Vec3(8 * (i % width), 8 * (i / (width * 32)), 8 * (i / width % 32));
            var sphere = new Sphere(center, 32);
            points.add(new RelayPoint(i, sphere));
            ranges.add(sphere);
        }
        final var base = List.copyOf(points);
        final var topology = new LinkTopology(points);
        final var grid = new GridRenderCache(1);
        var serial = new ProjectionOverlapBench(false);
        var async = new ProjectionOverlapBench(true);
        for (int step = -150; step < FRAMES; step++) {
            for (int i = 0; i < SIZE; i += 4) {
                double dx = 4 * Math.sin(i * 37 + step * 0.01);
                var sphere = new Sphere(base.get(i).range().center().add(dx, 0, 0), 32);
                points.set(i, new RelayPoint(i, sphere));
                ranges.set(i, sphere);
            }
            var batch = grid.surfaces(ranges, false);
            var first = step % 2 == 0 ? serial : async;
            var second = first == serial ? async : serial;
            var left = first.sample(pool, step, topology, points, batch);
            var right = second.sample(pool, step, topology, points, batch);
            if (left.size() != right.size() || left.isEmpty() || serial.bytes != async.bytes
                || serial.data.slice(0, serial.bytes).mismatch(async.data.slice(0, async.bytes)) != -1) {
                throw new IllegalStateException("Different geometry at " + step);
            }
            for (int i = 0; i < left.size(); i++) {
                if (left.start(i) != right.start(i) || left.end(i) != right.end(i)) {
                    throw new IllegalStateException("Stale endpoint at " + step);
                }
            }
        }
        serial.report(out, layers);
        async.report(out, layers);
    }

    private ProjectedLinks sample(ThreadPoolExecutor pool, int step, LinkTopology topology, List<RelayPoint> points, SurfaceBatch batch) {
        final long start = System.nanoTime();
        boolean submitted = false;
        List<LineSegment> result = null;
        if (!this.parallel) {
            result = topology.project(points);
        } else if (this.pending == null || this.pending.isDone()) {
            var snapshot = List.copyOf(points);
            this.pending = new FutureTask<>(() -> topology.project(snapshot));
            pool.execute(this.pending);
            submitted = true;
        } else if (step >= 0) {
            this.busy++;
        }
        var writer = new SurfaceWriter(this.data, Vec3.ZERO, SIZE);
        writer.write(batch, this.candidates);
        this.bytes = writer.writtenBytes();
        if (submitted && this.pending.isDone()) {
            result = this.pending.resultNow();
            if (step >= 0) {
                this.hits++;
            }
        }
        if (result == null) {
            result = topology.project(points);
        }
        if (step >= 0) {
            this.times[step] = System.nanoTime() - start;
            this.edges += result.size();
        }
        return (ProjectedLinks) result;
    }

    private void report(PrintWriter out, int layers) {
        Arrays.sort(this.times);
        int late = this.parallel ? FRAMES - this.hits - this.busy : 0;
        out.printf(Locale.ROOT, "%d,%s,%d,%.2f,%d,%d,%d,%.5f,%.5f,%.5f,%.5f,%.5f%n", layers, this.parallel ? "overlap" : "serial",
            FRAMES, this.edges / (double) FRAMES, this.hits, late, this.busy, Arrays.stream(this.times).average().orElseThrow() / 1e6,
            this.times[FRAMES / 2 - 1] / 1e6, this.times[FRAMES * 95 / 100 - 1] / 1e6,
            this.times[FRAMES * 99 / 100 - 1] / 1e6, this.times[FRAMES - 1] / 1e6);
    }
}
