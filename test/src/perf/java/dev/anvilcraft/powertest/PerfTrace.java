package dev.anvilcraft.powertest;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/// 仅在隔离游戏启用。一个区间从上一次 Post 采样到这一次 Post，包含刻间任务，不能当成实际刻时。
public enum PerfTrace {
    HOST, BLOCKS, DRONES, COMMIT, REBUILD, DISPATCH, VIEW,
    LEVEL, CACHE, BROADCAST, DISTANCE, UNLOAD, MANAGER, TRACKING, CONNECTION, PLAYER, WAIT, SEND,
    SAVE, PLAYERS, CHUNKS, ENTITIES, METADATA, FILE, WRITE, REPLACE, PLAYER_DATA, STATS, ADVANCEMENTS, BETWEEN, PARK, SLICE;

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
        out.print("stage,tick,op,interval_ns,tick_ns,uptime_ms");
        for (var phase : PHASES) {
            String name = phase.name().toLowerCase(Locale.ROOT);
            out.print("," + name + "_ns," + name + "_calls");
        }
        out.println();
    }

    public void time(Runnable task) {
        this.begin();
        try {
            task.run();
        } finally {
            this.end();
        }
    }

    public void begin() {
        if (ENABLED && this.depth++ == 0) {
            this.start = System.nanoTime();
        }
    }

    public void end() {
        if (ENABLED && --this.depth == 0) {
            long elapsed = System.nanoTime() - this.start;
            this.total += elapsed;
            if (this == WAIT && elapsed >= 10_000_000 && previous != 0) {
                // 只在诊断长等待结束后取栈；不能把处理任务的 managedBlock 全算成读盘。
                StringBuilder callers = new StringBuilder();
                for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
                    String name = frame.getClassName();
                    if (name.startsWith("net.minecraft.") && !frame.getMethodName().contains("$")) {
                        callers.append(' ').append(name.substring(name.lastIndexOf('.') + 1)).append('.')
                            .append(frame.getMethodName()).append(':').append(frame.getLineNumber());
                    }
                }
                System.out.println("PERF WAIT ms=" + elapsed / 1e6 + callers);
            }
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
        if (emit && (operation.equals("setup") || operation.equals("slice")) && COMMIT.calls == 0) {
            throw new IllegalStateException("Missing perf mixins");
        }
        if (emit) {
            out.print(stage + "," + tick + "," + operation + "," + (now - previous) + "," + times[tick % times.length]);
            out.print("," + ManagementFactory.getRuntimeMXBean().getUptime());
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
