package dev.anvilcraft.powertest.client;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.Locale;

/// 渲染线程更新的 JDB 采样点。用相邻 Post 之间的整帧间隔统计分位数。
final class ClientTestTelemetry {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LongArrayList INTERVALS = new LongArrayList(4096);
    static volatile int fps;
    static volatile long frameTimeNs;
    static volatile int width;
    static volatile int height;
    private static long last;

    private ClientTestTelemetry() {}

    static void frame(Minecraft minecraft) {
        long now = System.nanoTime();
        if (last != 0) {
            INTERVALS.add(now - last);
        }
        last = now;
        fps = minecraft.getFps();
        frameTimeNs = minecraft.getFrameTimeNs();
        width = minecraft.getWindow().getWidth();
        height = minecraft.getWindow().getHeight();
    }

    static String summary() {
        // 采样结束后再输出，避免长帧日志本身造成下一次停顿。由最后一帧反推时间，与 JVM 安全点日志对齐。
        long endMillis = System.currentTimeMillis() - (System.nanoTime() - last) / 1_000_000;
        long total = 0;
        for (int i = INTERVALS.size() - 1; i >= 0; i--) {
            long interval = INTERVALS.getLong(i);
            if (interval >= 50_000_000) {
                LOGGER.info("CLIENT_TEST_SLOW_FRAME endMs={} frameTimeNs={}", endMillis - total / 1_000_000, interval);
            }
            total += interval;
        }
        if (total == 0) {
            throw new IllegalStateException("no measured frames");
        }
        Arrays.sort(INTERVALS.elements(), 0, INTERVALS.size());
        return String.format(Locale.ROOT, "frames=%d fps=%.1f p50_ms=%.2f p95_ms=%.2f p99_ms=%.2f max_ms=%.2f",
            INTERVALS.size(), 1e9 * INTERVALS.size() / total, percentile(50), percentile(95), percentile(99), percentile(100));
    }

    private static double percentile(int percent) {
        return INTERVALS.getLong((INTERVALS.size() * percent - 1) / 100) / 1e6;
    }
}
