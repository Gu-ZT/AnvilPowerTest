package dev.anvilcraft.powertest;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/// 仅在隔离游戏启用。一个区间从上一次 Post 采样到这一次 Post，包含刻间任务，不能当成实际刻时。
public final class PerfTrace {
    private static final Map<String, PerfTrace> REGISTRY = new LinkedHashMap<>();
    public static final PerfTrace HOST = register("host");
    public static final PerfTrace BLOCKS = register("blocks");
    public static final PerfTrace DRONES = register("drones");
    public static final PerfTrace COMMIT = register("commit");
    public static final PerfTrace REBUILD = register("rebuild");
    public static final PerfTrace DISPATCH = register("dispatch");
    public static final PerfTrace VIEW = register("view");
    public static final PerfTrace LEVEL = register("level");
    public static final PerfTrace CACHE = register("cache");
    public static final PerfTrace BROADCAST = register("broadcast");
    public static final PerfTrace DISTANCE = register("distance");
    public static final PerfTrace UNLOAD = register("unload");
    public static final PerfTrace MANAGER = register("manager");
    public static final PerfTrace TRACKING = register("tracking");
    public static final PerfTrace CONNECTION = register("connection");
    public static final PerfTrace PLAYER = register("player");
    public static final PerfTrace WAIT = register("wait");
    public static final PerfTrace SEND = register("send");
    public static final PerfTrace SAVE = register("save");
    public static final PerfTrace PLAYERS = register("players");
    public static final PerfTrace CHUNKS = register("chunks");
    public static final PerfTrace ENTITIES = register("entities");
    public static final PerfTrace METADATA = register("metadata");
    public static final PerfTrace FILE = register("file");
    public static final PerfTrace WRITE = register("write");
    public static final PerfTrace REPLACE = register("replace");
    public static final PerfTrace PLAYER_DATA = register("player_data");
    public static final PerfTrace STATS = register("stats");
    public static final PerfTrace ADVANCEMENTS = register("advancements");
    public static final PerfTrace BETWEEN = register("between");
    public static final PerfTrace PARK = register("park");
    public static final PerfTrace SLICE = register("slice");

    static final boolean ENABLED = Boolean.getBoolean("power.trace");
    private static PerfTrace[] phases = new PerfTrace[0];
    private static PrintWriter out;
    private static long previous;
    private static String operation = "tick";
    private final String name;
    private long start;
    private int depth;
    private int calls;
    private long total;

    private PerfTrace(String name) {
        this.name = name;
    }

    /// 在启动采样前按名称登记一个服务端计时区间。CSV 列按注册顺序输出，采样过程中不查表。
    public static synchronized PerfTrace register(String name) {
        if (out != null) {
            throw new IllegalStateException("Trace columns already frozen");
        }
        if (!name.matches("[a-z][a-z0-9_]*") || REGISTRY.containsKey(name)) {
            throw new IllegalArgumentException("Invalid or duplicate trace name: " + name);
        }
        var phase = new PerfTrace(name);
        REGISTRY.put(name, phase);
        return phase;
    }

    static synchronized void open() throws IOException {
        phases = REGISTRY.values().toArray(PerfTrace[]::new);
        out = new PrintWriter(Files.newBufferedWriter(Path.of("trace.csv")));
        out.print("stage,tick,op,interval_ns,tick_ns,uptime_ms");
        for (var phase : phases) {
            String name = phase.name;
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
        for (var phase : phases) {
            if (phase.depth != 0) {
                throw new IllegalStateException("Unbalanced timing: " + phase.name);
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
