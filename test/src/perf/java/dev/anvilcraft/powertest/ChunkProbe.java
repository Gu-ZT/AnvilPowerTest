package dev.anvilcraft.powertest;

import dev.anvilcraft.powertest.client.PowerRangeRenderEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/// Drive actual chunk unload and reload by leaving the tracking area. Control keeps the same hosts, but skips wiring.
final class ChunkProbe {
    static final boolean ENABLED = "chunks".equals(System.getProperty("power.suite"));
    private static final boolean CONTROL = Boolean.getBoolean("power.control");
    private static final AtomicLong FRAME = new AtomicLong();
    private static volatile int tracked;
    private static volatile int surfaces;
    private static volatile int edges;
    private static PrintWriter out;
    private static int elapsed;
    private static long work;
    private static int calls;
    private static int unloaded;
    private static int loaded;
    private static int phase;
    private static long peak;
    private static long peakTick;
    private static long peakFrame;

    private ChunkProbe() {}

    static void begin() throws IOException {
        out = new PrintWriter(Files.newBufferedWriter(Path.of("chunks.csv")));
        out.println("control,phase,elapsed,tick_ms,calls,wire_ms,frame_ms,tracked,surfaces,edges");
        AnvilPowerTest.wiring = (count, operation) -> {
            calls += count;
            if (!CONTROL) {
                long start = System.nanoTime();
                operation.run();
                work += System.nanoTime() - start;
            }
        };
    }

    static void resetFrames() {
        FRAME.set(0);
    }

    static void frame(long interval, int sources) {
        tracked = sources;
        surfaces = PowerRangeRenderEvents.drawnRanges;
        edges = PowerRangeRenderEvents.emittedLinks;
        FRAME.accumulateAndGet(interval, Math::max);
    }

    static boolean tick(ServerLevel level, int moving) {
        var server = level.getServer();
        if (phase == 0 && elapsed == 90) {
            long start = System.nanoTime();
            boolean saved = server.saveEverything(true, false, false);
            System.out.println("PERF SAVE control=" + CONTROL + " saved=" + saved + " ms=" + (System.nanoTime() - start) / 1e6);
        }
        long[] times = server.getTickTimesNanos();
        long tick = times[server.getTickCount() % times.length];
        long frame = FRAME.getAndSet(0);
        peakFrame = Math.max(peakFrame, frame);
        peakTick = Math.max(peakTick, tick);
        peak = Math.max(peak, work);
        out.println(CONTROL + "," + phase + "," + elapsed + "," + tick / 1e6 + "," + calls + "," + work / 1e6 + "," + frame / 1e6
            + "," + tracked + "," + surfaces + "," + edges);
        if (phase == 1) {
            unloaded += calls;
        } else if (phase == 2) {
            loaded += calls;
        }
        elapsed++;
        calls = 0;
        work = 0;
        if (elapsed < 180) {
            return false;
        }
        int size = level.getData(AnvilPowerTest.NETWORK).at(new Vec3(0.5, 0.5, 0.5)).stream().mapToInt(grid -> grid.size()).max().orElse(0);
        System.out.println("PERF CHUNK " + phase + " control=" + CONTROL + " size=" + size + " tracked=" + tracked + " moves=" + moving
            + " surfaces=" + surfaces + " edges=" + edges + " detached=" + unloaded + " attached=" + loaded + " wire=" + peak / 1e6
            + " tick=" + peakTick / 1e6 + " frame=" + peakFrame / 1e6);
        out.flush();
        if (phase == 2) {
            out.close();
            if (tracked != 2048 || (!CONTROL && (moving != 512 || size != 2048 || surfaces != 2048 || edges == 0))) {
                throw new IllegalStateException("Grid not fully restored after returning");
            }
            return true;
        }
        elapsed = 0;
        peak = 0;
        peakTick = 0;
        peakFrame = 0;
        phase++;
        var player = server.getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, phase == 1 ? 1200.5 : 0.5, 272, 0.5, Set.of(), 0, 90, true);
        return false;
    }
}
