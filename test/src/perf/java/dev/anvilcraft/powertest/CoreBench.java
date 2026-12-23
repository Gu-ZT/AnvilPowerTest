package dev.anvilcraft.powertest;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerPort;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import dev.anvilcraft.power.client.LinkVisibilityBench;
import dev.anvilcraft.power.client.ProjectionOverlapBench;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/// Library microbenchmark. No game ticking, GPU or packet transport in these samples.
public final class CoreBench {
    private static long events;

    private CoreBench() {}

    public static void main(String[] args) throws IOException, InterruptedException {
        var dir = Files.createDirectories(Path.of(args[0]));
        if (args.length > 1 && args[1].equals("projection")) {
            ProjectionBench.run(dir.resolve("core.csv"));
            return;
        }
        try (var out = new PrintWriter(Files.newBufferedWriter(dir.resolve("core.csv")))) {
            if (args.length > 1 && args[1].equals("overlap")) {
                ProjectionOverlapBench.run(out);
                return;
            }
            if (args.length > 1 && args[1].equals("links")) {
                LinkVisibilityBench.run(out);
                return;
            }
            out.println("operation,n,layers,pitch,moving,samples,mean_ms,p95_ms,p99_ms,max_ms,events_or_edges");
            if (args.length > 1 && args[1].equals("unload")) {
                UnloadBench.run(out, 1);
                UnloadBench.run(out, 2);
                return;
            }
            if (args.length > 1 && !args[1].equals("all")) {
                throw new IllegalArgumentException("Unknown library benchmark " + args[1]);
            }
            run(out, 16, 1, 16, 32);
            run(out, 32, 1, 16, 64);
            run(out, 32, 1, 8, 64);
            run(out, 32, 1, 8, 256);
            run(out, 64, 1, 8, 512);
            run(out, 32, 2, 8, 512);
            run(out, 64, 1, 16, 256);
            run(out, 100, 1, 16, 64);
        }
    }

    private static void run(PrintWriter out, int width, int layers, int pitch, int moving) {
        int depth = width == 64 && pitch == 8 ? 32 : width;
        int n = width * depth * layers;
        final var network = new PowerNetwork();
        var ids = new ArrayList<Integer>();
        final var ports = new PowerPort[n];
        var base = new Vec3[n];
        for (int i = 0; i < n; i++) {
            base[i] = new Vec3(i % width * pitch + 0.5, i / (width * depth) * pitch + 0.5, i / width % depth * pitch + 0.5);
            ids.add(i);
        }
        Collections.shuffle(ids, new Random(42));
        events = 0;
        long before = System.nanoTime();
        for (int i = 0; i < n; i++) {
            ports[i] = network.connect(new Sphere(base[i], 32), Power.IDLE, (port, old, next) -> events++);
        }
        write(out, "connect", n, layers, pitch, 0, new long[]{System.nanoTime() - before}, events);
        long[] changes = new long[100];
        events = 0;
        for (int i = 0; i < changes.length; i++) {
            long begin = System.nanoTime();
            ports[0].setPower(new Power(i % 2, 0));
            changes[i] = System.nanoTime() - begin;
        }
        write(out, "power", n, layers, pitch, 0, changes, events);
        long[] times = new long[160];
        events = 0;
        for (int step = -1; step < times.length; step++) {
            long begin = System.nanoTime();
            for (int i = 0; i < moving; i++) {
                int id = ids.get(i);
                double dx = 4 * Math.sin(2 * Math.PI * (step + i * 37 % 160) / 160);
                ports[id].moveTo(base[id].add(dx, 0, 0));
            }
            if (step >= 0) {
                times[step] = System.nanoTime() - begin;
            }
        }
        if (ports[0].state().size() != n || events != 0) {
            throw new IllegalStateException("Unexpected split or state change");
        }
        write(out, "move", n, layers, pitch, moving, times, events);
        List<PowerRange> points = new ArrayList<>();
        for (PowerPort port : ports) {
            points.add(port.range());
        }
        long[] triangulation = new long[10];
        int edges = 0;
        for (int i = 0; i < triangulation.length; i++) {
            points.set(0, new Sphere(base[0].add(0.1 * i, 0, 0), 32));
            long begin = System.nanoTime();
            edges = DelaunayTriangulator.triangulate(points).size();
            triangulation[i] = System.nanoTime() - begin;
        }
        write(out, "triangulate", n, layers, pitch, moving, triangulation, edges);
        final long[] attach = new long[8];
        final long[] detach = new long[8];
        final long[] power = new long[8];
        for (int repeat = -1; repeat < attach.length; repeat++) {
            events = 0;
            long begin = System.nanoTime();
            network.batch(batch -> {
                for (var port : ports) {
                    port.close();
                }
            });
            if (repeat >= 0) {
                detach[repeat] = System.nanoTime() - begin;
            }
            if (events != n || !network.at(base[0]).isEmpty()) {
                throw new IllegalStateException("Incomplete batch removal");
            }
            events = 0;
            begin = System.nanoTime();
            network.batch(batch -> {
                for (int i = 0; i < n; i++) {
                    ports[i] = batch.connect(points.get(i), Power.IDLE, (port, old, next) -> events++);
                }
            });
            if (repeat >= 0) {
                attach[repeat] = System.nanoTime() - begin;
            }
            if (events != n || ports[0].state().size() != n) {
                throw new IllegalStateException("Incomplete batch connection");
            }
            events = 0;
            begin = System.nanoTime();
            network.batch(batch -> {
                for (var port : ports) {
                    batch.setPower(port, new Power(1, 2));
                }
            });
            if (repeat >= 0) {
                power[repeat] = System.nanoTime() - begin;
            }
            if (events != n || ports[0].state().balance() != -n) {
                throw new IllegalStateException("Incorrect batch accounting");
            }
        }
        write(out, "attach_batch", n, layers, pitch, 0, attach, n);
        write(out, "detach_batch", n, layers, pitch, 0, detach, n);
        write(out, "power_batch", n, layers, pitch, 0, power, n);
    }

    static void write(PrintWriter out, String kind, int n, int layers, int pitch, int moving, long[] data, long count) {
        Arrays.sort(data);
        double mean = Arrays.stream(data).average().orElseThrow() / 1e6;
        int size = data.length;
        out.printf(Locale.ROOT, "%s,%d,%d,%d,%d,%d,%.4f,%.4f,%.4f,%.4f,%d%n", kind, n, layers, pitch, moving, size, mean,
            data[(int) Math.ceil(0.95 * size) - 1] / 1e6, data[(int) Math.ceil(0.99 * size) - 1] / 1e6, data[size - 1] / 1e6, count);
        out.flush();
    }
}
