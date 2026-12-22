package dev.anvilcraft.powertest;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/// 仅在隔离游戏启用。一个区间从上一次 Post 采样到这一次 Post，包含刻间任务，不能当成实际刻时。
public enum PerfTrace {
    HOST, BLOCKS, DRONES, COMMIT, REBUILD, DISPATCH, VIEW,
    LEVEL, CACHE, BROADCAST, DISTANCE, UNLOAD, MANAGER, TRACKING, CONNECTION, PLAYER, WAIT, SEND,
    SAVE, PLAYERS, CHUNKS, ENTITIES, METADATA, FILE;

    static final boolean ENABLED = Boolean.getBoolean("power.trace");
    private static final PerfTrace[] PHASES = values();
    private static PrintWriter out;
    private static long previous;
    private static String operation = "tick";
    private long start;
    private int depth;
    private int calls;
    private long total;

    static void open() throws IOException {
        out = new PrintWriter(Files.newBufferedWriter(Path.of("trace.csv")));
        out.print("stage,tick,op,interval_ns,tick_ns");
        for (var phase : PHASES) {
            String name = phase.name().toLowerCase(Locale.ROOT);
            out.print("," + name + "_ns," + name + "_calls");
        }
        out.println();
    }

    public void begin() {
        if (ENABLED && this.depth++ == 0) {
            this.start = System.nanoTime();
        }
    }

    public void end() {
        if (ENABLED && --this.depth == 0) {
            this.total += System.nanoTime() - this.start;
            this.calls++;
        }
    }

    static void label(String name) {
        operation = name;
    }

    static void record(MinecraftServer server, int stage) {
        int tick = server.getTickCount();
        long[] times = server.getTickTimesNanos();
        long now = System.nanoTime();
        boolean emit = previous != 0 && stage >= 0;
        if (emit && operation.equals("setup") && COMMIT.calls == 0) {
            throw new IllegalStateException("Missing perf mixins");
        }
        if (emit) {
            out.print(stage + "," + tick + "," + operation + "," + (now - previous) + "," + times[tick % times.length]);
        }
        for (var phase : PHASES) {
            if (phase.depth != 0) {
                throw new IllegalStateException("Unbalanced timing: " + phase);
            }
            if (emit) {
                out.print("," + phase.total + "," + phase.calls);
            }
            phase.calls = 0;
            phase.total = 0;
        }
        if (emit) {
            out.println();
        }
        previous = now;
        operation = "tick";
    }

    static void close() {
        if (ENABLED) {
            out.close();
            if (out.checkError()) {
                throw new IllegalStateException("Failed to write trace.csv");
            }
        }
    }
}
