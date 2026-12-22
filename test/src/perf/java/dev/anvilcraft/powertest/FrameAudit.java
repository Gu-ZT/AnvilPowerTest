package dev.anvilcraft.powertest;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/// 同一场景内轮换三种采样强度，不改变显示、运动或结算。每三窗包含三种模式，后半程倒序。
public final class FrameAudit {
    static final boolean ENABLED = "audit".equals(System.getProperty("power.suite"));
    private static final String WINDOWS = "FVN" + "VNF" + "NFV" + "VFN" + "FNV" + "NVF";
    private static final int SECONDS = 3;
    static final int DURATION = WINDOWS.length() * SECONDS;
    private static int window;
    private static long begin;
    private static long verify;
    private static long submit;

    private FrameAudit() {}

    static void start(long previous, long start) {
        window = 0;
        if (start != 0 && previous > start) {
            window = Math.min(WINDOWS.length() - 1, (int) ((previous - start) / (SECONDS * 1_000_000_000L)));
        }
        submit = 0;
        begin = System.nanoTime();
    }

    static boolean scan() {
        return WINDOWS.charAt(window) != 'N';
    }

    static boolean checkViews() {
        return WINDOWS.charAt(window) == 'F';
    }

    static void scanned(long now) {
        verify = now - begin;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeSubmit(SubmitCustomGeometryEvent event) {
        begin = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterSubmit(SubmitCustomGeometryEvent event) {
        submit += System.nanoTime() - begin;
    }

    static long takeSubmit() {
        long elapsed = submit;
        submit = 0;
        return elapsed;
    }

    static String sample() {
        return "," + window + "," + WINDOWS.charAt(window) + "," + verify + "," + submit;
    }
}
