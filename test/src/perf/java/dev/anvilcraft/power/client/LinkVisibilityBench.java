package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.sun.management.ThreadMXBean;
import dev.anvilcraft.power.Sphere;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/// 成对重放同一帧，计入线段筛选和原版顶点写入，不包含共用的拓扑、插值、范围测试和 GPU。
public final class LinkVisibilityBench {
    private static final int FRAMES = 1000;
    private static final int FAR = 1408;
    private static final Vec3 CAMERA = new Vec3(0.5, 273.62, 0.5);
    private static final ThreadMXBean CPU = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private final long[] times = new long[FRAMES];
    private final boolean clip;
    private long allocated;
    private long edges;

    private LinkVisibilityBench(boolean clip) {
        this.clip = clip;
    }

    /// 用相同的 2,048 个中继回放俯视、斜视和贴近地平线的三个视角。
    ///
    /// @param out 写入对照数据的 CSV 流
    public static void run(PrintWriter out) {
        if (!CPU.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Thread allocation counters unavailable");
        }
        out.println("pitch,mode,frames,relays,visible_ranges,edges,bytes_per_frame,mean_ms,p50_ms,p95_ms,p99_ms,max_ms");
        var points = new ArrayList<RelayPoint>();
        for (int i = 0; i < 2048; i++) {
            var center = new Vec3(i % 64 * 8 - 251.5, 0.5, i / 64 * 8 - 123.5);
            points.add(new RelayPoint(i, new Sphere(center, 32)));
        }
        var topology = new LinkTopology(points);
        try (var buffer = new ByteBufferBuilder(1024 * 1024)) {
            for (int pitch : new int[]{90, 46, 35}) {
                measure(out, buffer, topology, List.copyOf(points), pitch);
            }
        }
    }

    private static void measure(PrintWriter out, ByteBufferBuilder buffer, LinkTopology topology, List<RelayPoint> base, int pitch) {
        var projection = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, 0.05f, FAR);
        var view = new Matrix4f().rotationX((float) Math.toRadians(pitch)).rotateY((float) Math.PI);
        var frustum = new Frustum(view, projection);
        frustum.prepare(CAMERA.x, CAMERA.y, CAMERA.z);
        var control = new LinkVisibilityBench(false);
        var filtered = new LinkVisibilityBench(true);
        var points = new ArrayList<>(base);
        double margin = 4.0 * FAR / (720 * projection.m11());
        var pose = new PoseStack().last();
        long ranges = 0;
        for (int step = -300; step < FRAMES; step++) {
            for (int i = 0; i < 512; i++) {
                var relay = base.get(4 * i);
                double dx = 0.15 * Math.sin(i * 37 + step * 0.02);
                points.set(4 * i, new RelayPoint(relay.id(), new Sphere(relay.range().center().add(dx, 0, 0), 32)));
            }
            int visible = 0;
            for (var point : points) {
                if (frustum.isVisible(point.range().bounds())) {
                    visible++;
                }
            }
            if (step >= 0) {
                ranges += visible;
            }
            var grid = new GridRenderState(RangeMesh.EMPTY, topology.project(points), 0x778899, 0);
            var frame = new PowerRangeFrame(List.of(grid), 0);
            var first = step % 2 == 0 ? control : filtered;
            var second = first == control ? filtered : control;
            Frustum test = visible == points.size() ? null : frustum;
            first.sample(step, frame, test, margin, pose, buffer);
            second.sample(step, frame, test, margin, pose, buffer);
        }
        if (filtered.edges == 0 || filtered.edges > control.edges || (pitch == 90) != (filtered.edges == control.edges)) {
            throw new IllegalStateException("Unexpected clipping at pitch " + pitch);
        }
        control.report(out, pitch, ranges);
        filtered.report(out, pitch, ranges);
    }

    private void sample(int step, PowerRangeFrame frame, Frustum frustum, double margin, PoseStack.Pose pose, ByteBufferBuilder buffer) {
        final long bytes = CPU.getCurrentThreadAllocatedBytes();
        final long start = System.nanoTime();
        if (this.clip && frustum != null) {
            frame = frame.cullLinks(frustum, margin);
        }
        var vertices = new BufferBuilder(buffer, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
        frame.drawLines(pose, vertices, CAMERA);
        try (var mesh = vertices.buildOrThrow()) {
            if (mesh.drawState().vertexCount() != frame.linkCount() * 4) {
                throw new IllegalStateException("Unexpected line vertex count");
            }
        }
        if (step >= 0) {
            this.times[step] = System.nanoTime() - start;
            this.allocated += CPU.getCurrentThreadAllocatedBytes() - bytes;
            this.edges += frame.linkCount();
        }
    }

    private void report(PrintWriter out, int pitch, long ranges) {
        Arrays.sort(this.times);
        out.printf(Locale.ROOT, "%d,%s,%d,2048,%.2f,%.2f,%.1f,%.5f,%.5f,%.5f,%.5f,%.5f%n", pitch, this.clip ? "links" : "frustum",
            FRAMES, ranges / (double) FRAMES, this.edges / (double) FRAMES, this.allocated / (double) FRAMES,
            Arrays.stream(this.times).average().orElseThrow() / 1e6, this.times[FRAMES / 2 - 1] / 1e6,
            this.times[FRAMES * 95 / 100 - 1] / 1e6,
            this.times[FRAMES * 99 / 100 - 1] / 1e6, this.times[FRAMES - 1] / 1e6);
    }
}
