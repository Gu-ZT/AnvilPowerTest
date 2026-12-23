package dev.anvilcraft.powertest;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Set;

/// 在同一片连线中继上切换远近机位与渲染路径，不拆网、不移动元件。
final class NearProbe {
    static final boolean ENABLED = "near".equals(System.getProperty("power.suite"));
    static final float YAW = 36.87f;
    static final float PITCH = 18;
    private static final List<String> MODES = List.of("full", "links", "shell", "off", "full");

    private NearProbe() {}

    static void addScenes(List<PerfScene> scenes) {
        int seconds = Integer.getInteger("power.seconds", 3);
        for (int view = 0; view < 2; view++) {
            for (String mode : MODES) {
                scenes.add(new PerfScene(16, 16, 1, 2, 0, mode, seconds));
            }
        }
    }

    static void position(ServerPlayer player, ServerLevel level, int stage) {
        if (stage == 0) {
            player.teleportTo(level, 24.5, 108, -31.5, Set.of(), YAW, PITCH, true);
        } else if (stage == MODES.size() + 1) {
            player.teleportTo(level, 5.3, 96.25, -5.9, Set.of(), YAW, PITCH, true);
        }
    }
}
