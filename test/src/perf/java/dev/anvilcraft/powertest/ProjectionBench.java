package dev.anvilcraft.powertest;

import com.sun.management.ThreadMXBean;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import dev.anvilcraft.power.client.PowerRangeRenderer;
import dev.anvilcraft.power.client.RelayPoint;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/// 固定游戏刻和已完成的候选拓扑，只改变帧内插值；不包含后台剖分、场景生成、外壳或 GPU。
final class ProjectionBench {
    private static final int SIZE = 2048;
    private static final int MOVERS = 512;
    private static final int FRAMES = 1000;

    private ProjectionBench() {}

    static void run(Path path) throws IOException, InterruptedException {
        try (var out = new PrintWriter(Files.newBufferedWriter(path))) {
            out.println("layers,relays,movers,frames,edges,bytes_per_frame,mean_ms,p95_ms,p99_ms,max_ms");
            measure(out, 1);
            measure(out, 2);
        }
    }

    private static void measure(PrintWriter out, int layers) throws InterruptedException {
        var cpu = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        if (!cpu.isThreadAllocatedMemorySupported() || !cpu.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Thread allocation counters unavailable");
        }
        int width = 64 / layers;
        var points = new ArrayList<RelayPoint>(SIZE);
        for (int i = 0; i < SIZE; i++) {
            Vec3 center = new Vec3(8 * (i % width), 8 * (i / (width * 32)), 8 * (i / width % 32));
            points.add(new RelayPoint(i, new Sphere(center, 32)));
        }
        Collections.shuffle(points, new Random(42));
        var base = List.copyOf(points);
        var renderer = new PowerRangeRenderer();
        Map<Long, List<PowerRange>> visible = Map.of(1L, List.of());
        Map<Long, List<RelayPoint>> groups = Map.of(1L, points);
        long deadline = System.nanoTime() + 10_000_000_000L;
        int edges = 0;
        while (edges == 0) {
            edges = renderer.extractAnalytic(visible, groups, Set.of(), 10, 0).linkCount();
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("No initial topology");
            }
            Thread.sleep(1);
        }
        long bytes = 0;
        long[] times = new long[FRAMES];
        for (int step = -300; step < FRAMES; step++) {
            float fraction = Math.floorMod(step, 100) / 100f;
            for (int i = 0; i < MOVERS; i++) {
                var relay = base.get(i);
                var center = relay.range().center().add(0.15 * fraction * Math.sin(i * 37), 0, 0);
                points.set(i, new RelayPoint(relay.id(), new Sphere(center, 32)));
            }
            long allocated = cpu.getCurrentThreadAllocatedBytes();
            long before = System.nanoTime();
            var frame = renderer.extractAnalytic(visible, groups, Set.of(), 10, fraction);
            if (step >= 0) {
                times[step] = System.nanoTime() - before;
                bytes += cpu.getCurrentThreadAllocatedBytes() - allocated;
            }
            if (frame.linkCount() != edges) {
                throw new IllegalStateException("Unexpected edge count");
            }
        }
        Arrays.sort(times);
        out.printf(Locale.ROOT, "%d,%d,%d,%d,%d,%.1f,%.4f,%.4f,%.4f,%.4f%n", layers, SIZE, MOVERS, FRAMES, edges,
            bytes / (double) FRAMES, Arrays.stream(times).average().orElseThrow() / 1e6,
            times[FRAMES * 95 / 100 - 1] / 1e6, times[FRAMES * 99 / 100 - 1] / 1e6, times[FRAMES - 1] / 1e6);
    }
}
