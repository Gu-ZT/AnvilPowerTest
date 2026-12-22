package dev.anvilcraft.powertest;

import dev.anvilcraft.power.PowerNetwork;
import net.minecraft.server.MinecraftServer;

import java.util.concurrent.atomic.AtomicLong;

/// 独立记录计划、世界操作、提交、批间等待以及建场至开放显示期间的峰值。
final class PlacementTrial {
    static final String HEADER = ",placement,slices,wall_ns,slice_max_ns,setup_frame_ns,setup_tick_ns,setup_post_ns";
    static final String MODE = System.getProperty("power.placement", "burst");
    final DevicePlacement pending = new DevicePlacement();
    private final AtomicLong frame = new AtomicLong();
    private final long start = System.nanoTime();
    private long previous = this.start;
    private long tick;
    private long interval;
    private long peak;
    private long wall;
    private int slices;
    long host;
    long work;

    PlacementTrial() {
        if (!MODE.equals("staged") && !MODE.equals("burst")) {
            throw new IllegalArgumentException("Unknown placement: " + MODE);
        }
    }

    void sample(MinecraftServer server) {
        long now = System.nanoTime();
        this.interval = Math.max(this.interval, now - this.previous);
        this.previous = now;
        long[] times = server.getTickTimesNanos();
        this.tick = Math.max(this.tick, times[server.getTickCount() % times.length]);
    }

    void frame(long elapsed) {
        this.frame.accumulateAndGet(elapsed, Math::max);
    }

    void burst(PowerNetwork network, Runnable setup) {
        PerfTrace.label("setup");
        network.batch(batch -> {
            PerfTrace.HOST.begin();
            setup.run();
            PerfTrace.HOST.end();
            this.host = System.nanoTime() - this.start;
        });
        this.work = System.nanoTime() - this.start;
        this.wall = this.work;
        this.peak = this.work;
        this.slices = 1;
    }

    void advance(PowerNetwork network) {
        PerfTrace.label("slice");
        long before = System.nanoTime();
        long planning = 0;
        if (this.slices == 0) {
            planning = before - this.start;
        }
        PerfTrace.SLICE.begin();
        this.host += planning + this.pending.advance(network, 160, 6_000_000L);
        PerfTrace.SLICE.end();
        long end = System.nanoTime();
        long elapsed = end - before + planning;
        this.work += elapsed;
        this.wall = end - this.start;
        this.peak = Math.max(this.peak, elapsed);
        this.slices++;
    }

    String fields() {
        return "," + MODE + "," + this.slices + "," + this.wall + "," + this.peak
            + "," + this.frame.get() + "," + this.tick + "," + this.interval;
    }
}
