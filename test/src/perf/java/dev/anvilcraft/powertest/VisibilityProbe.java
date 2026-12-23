package dev.anvilcraft.powertest;

import dev.anvilcraft.powertest.client.PowerRangeRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;

import java.util.List;
import java.util.function.Consumer;

/// 同一批运动源、同一视角内正反轮换。仅改变观察方向或在相机和电网之间搭建真实石板。
final class VisibilityProbe {
    static final boolean ENABLED = "visibility".equals(System.getProperty("power.suite"));
    static final String HEADER = ",view,window,pitch_deg,stone_center,stone_side,edge_candidates,submit_ns";
    private static final List<String> VIEWS = List.of("empty", "panorama", "oblique", "wall", "opening", "restored");
    private static final List<String> MODES = List.of("off", "frustum", "links", "occlusion");
    private static final int SECONDS = 3;
    private static final BlockPos CENTER = new BlockPos(0, 264, 0);
    private static final BlockPos SIDE = CENTER.east(5);
    private static long nextCheck;
    private static boolean reported;
    private static int window;
    private static float pitch;
    private static boolean center;
    private static boolean side;

    private VisibilityProbe() {}

    static void addScenes(List<PerfScene> scenes) {
        for (int i = 1; i < VIEWS.size(); i++) {
            scenes.add(new PerfScene(64, 32, 1, 8, 512, "full", SECONDS * 2 * MODES.size()));
        }
    }

    // 只隔离稳态剔除实验：先确认设备所在的 512 个区块及西侧突出盒所在区块均已抵达。
    // 不在建场后等待源数、网号或显示状态变为正确；它们仍是每一帧的硬性检查。
    static boolean loaded(Minecraft game, long elapsed) {
        if (Boolean.getBoolean("power.control")) {
            return true;
        }
        if (elapsed > 90_000_000_000L) {
            throw new IllegalStateException("Timed out waiting for visibility test chunks");
        }
        if (elapsed < nextCheck || game.level == null) {
            return false;
        }
        nextCheck = elapsed + 250_000_000L;
        var chunks = game.level.getChunkSource();
        for (int x = -16; x < 16; x++) {
            for (int z = -8; z < 8; z++) {
                if (!chunks.hasChunk(x, z)) {
                    return false;
                }
            }
        }
        return chunks.hasChunk(-18, -8);
    }

    static void mismatch(RangeSource source, long expectedId) {
        if (!reported) {
            System.out.println("PERF MISMATCH " + source.displayRange(0).center() + " view=" + source.view() + " expected=" + expectedId);
            reported = true;
        }
    }

    static float pitch(int stage) {
        return stage == 2 ? 46 : 90;
    }

    static void build(ServerLevel level, int stage, Consumer<Runnable> operations) {
        if (stage < 3) {
            return;
        }
        for (int x = -16; x <= 16; x++) {
            for (int z = -10; z <= 10; z++) {
                if (stage == 4 && (Math.abs(x) > 2 || Math.abs(z) > 2)) {
                    continue;
                }
                var pos = CENTER.offset(x, 0, z);
                var block = stage == 3 ? Blocks.STONE : Blocks.AIR;
                operations.accept(() -> level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS));
            }
        }
    }

    static void begin(ExtractLevelRenderStateEvent event, int stage, long previous, long start) {
        FrameAudit.takeSubmit();
        pitch = event.getRenderState().cameraRenderState.xRot;
        center = event.getLevel().getBlockState(CENTER).is(Blocks.STONE);
        side = event.getLevel().getBlockState(SIDE).is(Blocks.STONE);
        window = -1;
        if (start == 0 || stage <= 0) {
            PowerRangeRenderEvents.setCullingMode("occlusion");
            return;
        }
        window = (int) ((previous - start) / (SECONDS * 1_000_000_000L));
        window = Math.clamp(window, 0, 2 * MODES.size() - 1);
        int index = window;
        if (window >= MODES.size()) {
            index = 2 * MODES.size() - 1 - window;
        }
        PowerRangeRenderEvents.setCullingMode(MODES.get((index + stage - 1) % MODES.size()));
    }

    static String sample(int stage) {
        return "," + VIEWS.get(stage) + "," + window + "," + pitch + "," + center + "," + side + ","
            + PowerRangeRenderEvents.candidateLinks + "," + FrameAudit.takeSubmit();
    }
}
