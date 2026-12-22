package dev.anvilcraft.powertest;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/// 从第一批建造前的 Post 到最后一次采样后的 Post 连续计数。换场时不重置时钟，截图和刻间等待也计入。
final class Continuity {
    private static final long LIMIT = 100_000_000L;
    private final List<String> rows = new ArrayList<>();
    private long start;
    private long previous;
    private long previousPre;
    private long maxPre;
    private int prePeakTick;
    private int longStarts;
    private int first;
    private int last;
    private int postPeakTick;
    private int tickPeakTick;
    private int frames;
    private long maxFrame;
    private long maxTick;
    private long maxPost;
    private int longFrames;
    private int longTicks;
    private int longIntervals;

    Continuity(int tick, long tickStart) {
        this.previousPre = tickStart;
        this.rows.add("stage,from_tick,to_tick,start_ns,end_ns,frames,frame_max_ms,tick_max_ms,post_max_ms,"
            + "peak_tick,peak_post_tick,long_frames,long_ticks,long_posts,pre_max_ms,peak_pre_tick,long_pres");
        this.first = tick;
        this.last = tick;
        this.previous = System.nanoTime();
        this.start = this.previous;
    }

    synchronized void frame(long interval) {
        this.frames++;
        this.maxFrame = Math.max(this.maxFrame, interval);
        if (interval >= LIMIT) {
            this.longFrames++;
        }
    }

    // 只在服务器线程操作，不与渲染线程争用帧计数锁。
    void post(MinecraftServer server, long tickStart) {
        int tick = server.getTickCount();
        if (tick != this.last + 1) {
            throw new IllegalStateException("Non-contiguous server ticks: " + this.last + " -> " + tick);
        }
        this.last = tick;
        long pre = tickStart - this.previousPre;
        if (pre <= 0) {
            throw new IllegalStateException("Missing tick start for " + tick);
        }
        this.previousPre = tickStart;
        if (pre > this.maxPre) {
            this.maxPre = pre;
            this.prePeakTick = tick;
        }
        if (pre >= LIMIT) {
            this.longStarts++;
        }
        long now = System.nanoTime();
        long interval = now - this.previous;
        this.previous = now;
        long[] times = server.getTickTimesNanos();
        long duration = times[tick % times.length];
        if (duration > this.maxTick) {
            this.maxTick = duration;
            this.tickPeakTick = tick;
        }
        if (interval > this.maxPost) {
            this.maxPost = interval;
            this.postPeakTick = tick;
        }
        if (duration >= LIMIT) {
            this.longTicks++;
        }
        if (interval >= LIMIT) {
            this.longIntervals++;
        }
    }

    synchronized void next() {
        this.rows.add(this.rows.size() + "," + this.first + "," + this.last + "," + this.start + "," + this.previous + "," + this.frames
            + "," + this.maxFrame / 1e6 + "," + this.maxTick / 1e6 + "," + this.maxPost / 1e6 + "," + this.tickPeakTick + ","
            + this.postPeakTick + "," + this.longFrames + "," + this.longTicks + "," + this.longIntervals
            + "," + this.maxPre / 1e6 + "," + this.prePeakTick + "," + this.longStarts);
        this.start = this.previous;
        this.first = this.last;
        this.maxFrame = 0;
        this.maxTick = 0;
        this.maxPost = 0;
        this.maxPre = 0;
        this.longStarts = 0;
        this.frames = 0;
        this.longFrames = 0;
        this.longTicks = 0;
        this.longIntervals = 0;
    }

    void save() {
        try {
            Files.write(Path.of("continuity.csv"), this.rows);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
