package dev.anvilcraft.powertest;

import dev.anvilcraft.powertest.client.PowerRangeRenderEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/// Drive actual chunk unload and reload by leaving the tracking area. Control keeps the same hosts, but skips wiring.
final class ChunkProbe {
    static final boolean ENABLED = "chunks".equals(System.getProperty("power.suite"));
    static final boolean CONTROL = Boolean.getBoolean("power.control");
    private static final String TRAVEL = System.getProperty("power.travel", "direct");
    private static final AtomicReference<FramePeak> FRAME = new AtomicReference<>(FramePeak.EMPTY);
    private static final RuntimeMXBean RUNTIME = ManagementFactory.getRuntimeMXBean();
    private static volatile long displayedGrid;
    private static volatile int tracked;
    private static volatile int surfaces;
    private static volatile int edges;
    private static PrintWriter out;
    private static int elapsed;
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static long work;
    private static long cpu;
    private static int batches;
    private static int largest;
    private static long longest;
    private static long uptime;
    private static int calls;
    private static int unloaded;
    private static int loaded;
    private static int phase;
    private static long peak;
    private static long peakTick;
    private static long peakFrame;
    private static @Nullable SurveyDestination destination;
    private static long requested;
    private static long previous;

    private ChunkProbe() {}

    static void begin() throws IOException {
        if (!Set.of("direct", "prepared").contains(TRAVEL)) {
            throw new IllegalArgumentException("Unknown travel mode: " + TRAVEL);
        }
        out = new PrintWriter(Files.newBufferedWriter(Path.of("chunks.csv")));
        out.println("control,phase,elapsed,tick_ms,calls,wire_ms,frame_ms,tracked,surfaces,edges,"
            + "batches,max_batch_size,max_batch_ms,wire_cpu_ms,max_batch_end_uptime_ms,travel,post_ns,"
            + "frame_extract_ns,frame_submit_ns,frame_tracked,frame_uptime_ms");
        AnvilPowerTest.wiring = (count, operation) -> {
            calls += count;
            if (!CONTROL) {
                long thread = threadTime();
                long start = System.nanoTime();
                operation.run();
                long duration = System.nanoTime() - start;
                work += duration;
                cpu += threadTime() - thread;
                batches++;
                if (duration > longest) {
                    longest = duration;
                    largest = count;
                    uptime = ManagementFactory.getRuntimeMXBean().getUptime();
                }
            }
        };
    }

    private static long threadTime() {
        return CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : 0;
    }

    static void resetFrames() {
        previous = System.nanoTime();
        FRAME.set(FramePeak.EMPTY);
    }

    static void frame(long interval, int sources, long gridId, long extract, long submit) {
        displayedGrid = gridId;
        tracked = sources;
        surfaces = PowerRangeRenderEvents.drawnRanges;
        edges = PowerRangeRenderEvents.emittedLinks;
        FRAME.accumulateAndGet(new FramePeak(interval, extract, submit, sources, RUNTIME.getUptime()), FramePeak::longer);
    }

    static boolean tick(ServerLevel level, int moving) {
        var server = level.getServer();
        long now = System.nanoTime();
        final long interval = now - previous;
        previous = now;
        if (phase == 0 && elapsed == 90) {
            long start = System.nanoTime();
            boolean saved = server.saveEverything(true, false, false);
            System.out.println("PERF SAVE control=" + CONTROL + " saved=" + saved + " ms=" + (System.nanoTime() - start) / 1e6);
        }
        long[] times = server.getTickTimesNanos();
        long tick = times[server.getTickCount() % times.length];
        FramePeak longestFrame = FRAME.getAndSet(FramePeak.EMPTY);
        long frame = longestFrame.duration();
        peakFrame = Math.max(peakFrame, frame);
        peakTick = Math.max(peakTick, tick);
        peak = Math.max(peak, work);
        out.println(CONTROL + "," + phase + "," + elapsed + "," + tick / 1e6 + "," + calls + "," + work / 1e6 + "," + frame / 1e6
            + "," + tracked + "," + surfaces + "," + edges + "," + batches + "," + largest + "," + longest / 1e6
            + "," + cpu / 1e6 + "," + uptime + "," + TRAVEL + "," + interval
            + "," + longestFrame.extract() + "," + longestFrame.submit() + "," + longestFrame.tracked() + "," + longestFrame.uptime());
        if (phase == 1) {
            unloaded += calls;
        } else if (phase == 2) {
            loaded += calls;
        }
        elapsed++;
        calls = 0;
        work = 0;
        cpu = 0;
        batches = 0;
        largest = 0;
        longest = 0;
        uptime = 0;
        if (destination != null) {
            tryTravel(level);
        }
        if (elapsed < 180) {
            return false;
        }
        if (destination != null) {
            throw new IllegalStateException("Destination unavailable after 180 ticks");
        }
        var grids = level.getData(AnvilPowerTest.NETWORK).at(new Vec3(0.5, 0.5, 0.5));
        int size = grids.stream().mapToInt(grid -> grid.size()).max().orElse(0);
        long serverGrid = grids.stream().mapToLong(grid -> grid.id()).findFirst().orElse(0);
        System.out.println("PERF CHUNK " + phase + " control=" + CONTROL + " size=" + size + " tracked=" + tracked + " moves=" + moving
            + " surfaces=" + surfaces + " edges=" + edges + " detached=" + unloaded + " attached=" + loaded + " wire=" + peak / 1e6
            + " tick=" + peakTick / 1e6 + " frame=" + peakFrame / 1e6 + " serverGrid=" + serverGrid + " clientGrid=" + displayedGrid);
        out.flush();
        if (phase == 1 && (size != 0 || moving != 0 || tracked != 0 || surfaces != 0 || edges != 0 || (!CONTROL && unloaded != 2048))) {
            throw new IllegalStateException("Old grid or client range sources survived teleport");
        }
        if (!CONTROL && phase != 1 && (grids.size() != 1 || serverGrid != displayedGrid)) {
            throw new IllegalStateException("Mismatched server grid and displayed grid");
        }
        if (phase == 2) {
            out.close();
            if (loaded != 2048 || tracked != 2048
                || (!CONTROL && (moving != 512 || size != 2048 || surfaces != 2048 || edges == 0))) {
                throw new IllegalStateException("Grid not fully restored after returning");
            }
            return true;
        }
        elapsed = 0;
        peak = 0;
        peakTick = 0;
        peakFrame = 0;
        phase++;
        requested = System.nanoTime();
        destination = new SurveyDestination(new Vec3(phase == 1 ? 1200.5 : 0.5, 272, 0.5));
        tryTravel(level);
        return false;
    }

    private static void tryTravel(ServerLevel level) {
        var target = destination;
        if (target == null || (TRAVEL.equals("prepared") && !target.prepare(level))) {
            return;
        }
        var player = level.getServer().getPlayerList().getPlayers().getFirst();
        Vec3 pos = target.position();
        long before = System.nanoTime();
        if (!player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), 0, 90, true)) {
            throw new IllegalStateException("Teleport rejected");
        }
        long end = System.nanoTime();
        destination = null;
        System.out.println("PERF TRAVEL " + phase + " mode=" + TRAVEL + " elapsed=" + elapsed
            + " total=" + (end - requested) / 1e6 + " teleport=" + (end - before) / 1e6);
    }
}
